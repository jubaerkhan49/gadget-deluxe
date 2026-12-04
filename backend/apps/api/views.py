import csv
import datetime
import calendar
from decimal import Decimal
import re
import uuid
from django.db import models
from django.http import HttpResponse
from rest_framework import viewsets, filters, permissions, status
from rest_framework.parsers import MultiPartParser, FormParser, JSONParser
from rest_framework.views import APIView
from rest_framework.response import Response
from rest_framework.decorators import action
from django_filters.rest_framework import DjangoFilterBackend

from django.utils import timezone
from django.core.cache import cache
from apps.accounts.models import User, EmployeeApplication, EmployeeProfileUpdateRequest, FCMDeviceToken
from apps.inventory.models import Device, DeviceStatus, DeviceVariant, DeviceHistory, DeviceAssignment, Photo
from apps.shipments.models import Shipment, Supplier
from apps.customers.models import Customer
from apps.sales.models import Sale, DeviceSaleRequest
from apps.repairs.models import Repair, RepairStatus
from apps.sickw.models import SickwReport
from apps.sickw.parser import SickwParser
from apps.core.fcm_utils import notify_admins_new_sale_request, notify_employee_sale_result

from apps.orders.models import OtherGoodsOrder, TrackingStage, ProductCategory

from .serializers import (
    UserSerializer, DeviceSerializer, ShipmentSerializer, SupplierSerializer,
    CustomerSerializer, SaleSerializer, RepairSerializer, SickwReportSerializer,
    OtherGoodsOrderSerializer, PublicOrderTrackingSerializer, EmployeeApplicationSerializer,
    EmployeeProfileUpdateRequestSerializer, DeviceSaleRequestSerializer, DevicePhotoSerializer,
    DeviceAssignmentSerializer
)


def _is_admin_user(user):
    if not user or not user.is_authenticated:
        return False
    return (
        user.role in [User.Role.ADMIN, User.Role.MANAGER]
        or user.is_superuser
        or user.username.lower() in ['jubaer', 'admin']
    )


def _parse_local_date_or_datetime(raw_value):
    """Parse YYYY-MM-DD (at noon local TZ) or ISO datetime into an aware datetime."""
    if not raw_value:
        return None
    from django.utils.dateparse import parse_date, parse_datetime
    raw_str = str(raw_value).strip()
    parsed_date = parse_date(raw_str)
    if parsed_date:
        return timezone.make_aware(
            datetime.datetime.combine(parsed_date, datetime.time(12, 0)),
            timezone.get_current_timezone()
        )
    parsed_dt = parse_datetime(raw_str)
    if parsed_dt:
        if timezone.is_naive(parsed_dt):
            return timezone.make_aware(parsed_dt, timezone.get_current_timezone())
        return parsed_dt
    return None

class UserViewSet(viewsets.ModelViewSet):
    """API endpoint to list and create system users / employees for device assignment."""
    queryset = User.objects.filter(is_active=True).order_by('username')
    serializer_class = UserSerializer
    permission_classes = [permissions.IsAuthenticated]
    search_fields = ['username', 'first_name', 'last_name', 'email']

    @action(detail=False, methods=['get'])
    def me(self, request):
        """Returns currently authenticated user profile and assigned device metrics."""
        user = request.user
        assigned_devices_count = user.assigned_devices.exclude(current_status=DeviceStatus.SOLD).count()
        return Response({
            'id': user.id,
            'username': user.username,
            'email': user.email,
            'first_name': user.first_name,
            'last_name': user.last_name,
            'role': user.role,
            'phone': user.phone,
            'assigned_devices_count': assigned_devices_count
        })

    @action(detail=False, methods=['post'], url_path='change-password')
    def change_password(self, request):
        """
        Allows currently logged-in admin or employee to change their password.
        Expected body: { 'old_password': str, 'new_password': str }
        """
        user = request.user
        old_password = request.data.get('old_password', '')
        new_password = request.data.get('new_password', '')

        if not old_password or not new_password:
            return Response(
                {"error": "Both current password and new password are required."},
                status=status.HTTP_400_BAD_REQUEST
            )

        if not user.check_password(old_password):
            return Response(
                {"error": "Current password is incorrect."},
                status=status.HTTP_400_BAD_REQUEST
            )

        if len(new_password) < 6:
            return Response(
                {"error": "New password must be at least 6 characters long."},
                status=status.HTTP_400_BAD_REQUEST
            )

        user.set_password(new_password)
        user.save()

        return Response({"success": True, "message": "Password changed successfully."})

    @action(detail=False, methods=['post', 'patch'], url_path='update-profile')
    def update_profile(self, request):
        """
        Allows currently logged-in user to update their personal information
        (first_name, last_name, email, phone).
        Admins/Managers update immediately.
        Employees submit a change request that requires administrator approval.
        """
        user = request.user
        data = request.data
        is_admin = user.role in [User.Role.ADMIN, User.Role.MANAGER] or user.is_superuser or user.username.lower() in ['jubaer', 'admin']

        new_first_name = data.get('first_name', user.first_name).strip() if 'first_name' in data else user.first_name
        new_last_name = data.get('last_name', user.last_name).strip() if 'last_name' in data else user.last_name
        new_email = data.get('email', user.email).strip().lower() if 'email' in data else user.email
        new_phone = data.get('phone', user.phone).strip() if 'phone' in data else user.phone

        if is_admin:
            user.first_name = new_first_name
            user.last_name = new_last_name
            user.email = new_email
            user.phone = new_phone
            user.save()

            assigned_devices_count = user.assigned_devices.exclude(current_status=DeviceStatus.SOLD).count()
            return Response({
                "success": True,
                "pending_approval": False,
                "message": "Profile updated successfully.",
                "user": {
                    'id': user.id,
                    'username': user.username,
                    'email': user.email,
                    'first_name': user.first_name,
                    'last_name': user.last_name,
                    'role': user.role,
                    'phone': user.phone,
                    'assigned_devices_count': assigned_devices_count
                }
            })
        else:
            # Employee: require Admin approval
            # Check if there is already a pending request or create a new one
            update_req, created = EmployeeProfileUpdateRequest.objects.update_or_create(
                user=user,
                status=EmployeeProfileUpdateRequest.Status.PENDING,
                defaults={
                    'first_name': new_first_name,
                    'last_name': new_last_name,
                    'email': new_email,
                    'phone': new_phone,
                    'reviewed_by': None,
                    'review_notes': None,
                }
            )

            return Response({
                "success": True,
                "pending_approval": True,
                "message": "Your profile update request has been submitted to Admin for approval. Your changes will reflect once approved.",
                "request": EmployeeProfileUpdateRequestSerializer(update_req).data
            })

    def create(self, request, *args, **kwargs):
        if not _is_admin_user(request.user):
            return Response(
                {"error": "Only administrators can create employee accounts."},
                status=status.HTTP_403_FORBIDDEN
            )
        return super().create(request, *args, **kwargs)

    def update(self, request, *args, **kwargs):
        if not _is_admin_user(request.user):
            return Response(
                {"error": "Only administrators can update employee accounts."},
                status=status.HTTP_403_FORBIDDEN
            )

        target_user = self.get_object()
        is_primary_target = target_user.username.lower() in ['jubaer', 'admin'] or target_user.is_superuser
        if is_primary_target:
            if request.user.id != target_user.id and not request.user.is_superuser and request.user.username.lower() not in ['jubaer', 'admin']:
                return Response(
                    {"error": "Only primary administrators can edit this account."},
                    status=status.HTTP_403_FORBIDDEN
                )
            req_username = request.data.get('username')
            if req_username is not None and str(req_username).strip() != target_user.username:
                return Response(
                    {"error": "Primary administrator username cannot be changed."},
                    status=status.HTTP_400_BAD_REQUEST
                )
            req_role = request.data.get('role')
            if req_role is not None and req_role != target_user.role:
                return Response(
                    {"error": "Primary administrator role cannot be changed."},
                    status=status.HTTP_400_BAD_REQUEST
                )

        return super().update(request, *args, **kwargs)

    def destroy(self, request, *args, **kwargs):
        """
        Permanently deletes an employee user account, unassigns devices in their custody,
        and wipes any associated application records & uploaded images to free database storage.
        """
        if not (request.user.role in [User.Role.ADMIN, User.Role.MANAGER] or request.user.is_superuser or request.user.username in ['jubaer', 'admin']):
            return Response(
                {"error": "Only administrators can delete employee accounts."},
                status=status.HTTP_403_FORBIDDEN
            )

        user_to_delete = self.get_object()

        if user_to_delete.username.lower() in ['jubaer', 'admin'] or user_to_delete.is_superuser:
            return Response(
                {"error": "Primary administrator and superuser accounts cannot be deleted."},
                status=status.HTTP_400_BAD_REQUEST
            )

        if user_to_delete.id == request.user.id:
            return Response(
                {"error": "You cannot delete your own account while logged in."},
                status=status.HTTP_400_BAD_REQUEST
            )

        # Unassign any active devices in their custody
        Device.objects.filter(current_owner=user_to_delete).update(current_owner=None)

        # Delete any associated EmployeeApplications and wipe photo / base64 image data to free storage
        EmployeeApplication.objects.filter(
            models.Q(created_user=user_to_delete) | models.Q(email__iexact=user_to_delete.email)
        ).delete()

        username = user_to_delete.username
        user_to_delete.delete()

        return Response({
            "success": True,
            "message": f"Employee @{username} and all associated data/storage deleted successfully."
        })

    @action(detail=False, methods=['post'], url_path='register-fcm-token')
    def register_fcm_token(self, request):
        """
        Registers an FCM device push token for the currently logged-in user.
        Body: { "token": "...", "device_type": "android" }
        """
        token = request.data.get('token')
        device_type = request.data.get('device_type', 'android')

        if not token or not str(token).strip():
            return Response({"error": "Device token is required."}, status=status.HTTP_400_BAD_REQUEST)

        token = str(token).strip()
        fcm_obj, created = FCMDeviceToken.objects.update_or_create(
            token=token,
            defaults={'user': request.user, 'device_type': device_type}
        )

        return Response({
            "success": True,
            "message": "FCM device token registered successfully.",
            "created": created,
            "user": request.user.username
        }, status=status.HTTP_200_OK)


class RegisterFCMTokenAPIView(APIView):
    """
    Standalone endpoint for registering an FCM push notification token.
    POST /api/auth/register-fcm-token/
    Body: { "token": "...", "device_type": "android" }
    """
    permission_classes = [permissions.IsAuthenticated]

    def post(self, request):
        token = request.data.get('token')
        device_type = request.data.get('device_type', 'android')

        if not token or not str(token).strip():
            return Response({"error": "Device token is required."}, status=status.HTTP_400_BAD_REQUEST)

        token = str(token).strip()
        fcm_obj, created = FCMDeviceToken.objects.update_or_create(
            token=token,
            defaults={'user': request.user, 'device_type': device_type}
        )

        return Response({
            "success": True,
            "message": "FCM device token registered successfully.",
            "created": created,
            "user": request.user.username
        }, status=status.HTTP_200_OK)


class FCMDiagnosticStatusAPIView(APIView):
    """
    Returns diagnostic details on Firebase initialization and registered device tokens.
    GET /api/fcm/status/
    """
    permission_classes = [permissions.AllowAny]

    def get(self, request):
        from apps.core.fcm_utils import get_fcm_diagnostic_status
        status_data = get_fcm_diagnostic_status()
        status_data["caller"] = request.user.username if request.user.is_authenticated else "anonymous_browser"
        return Response(status_data)


class FCMTestPushAPIView(APIView):
    """
    Sends a test push notification to the requesting user's registered devices.
    POST /api/fcm/test-push/
    Optional Body/Query: { "username": "jubaer" }
    """
    permission_classes = [permissions.AllowAny]

    def post(self, request):
        from apps.core.fcm_utils import send_test_push_to_user
        from apps.accounts.models import User
        target_username = request.data.get('username') or request.query_params.get('username')
        if not target_username and request.user.is_authenticated:
            target_username = request.user.username
        if not target_username:
            target_username = 'jubaer'

        user = User.objects.filter(username__iexact=target_username).first()
        if not user:
            user = User.objects.filter(is_superuser=True).first()

        if not user:
            return Response({"success": False, "message": f"User '{target_username}' not found."}, status=status.HTTP_404_NOT_FOUND)

        success, message = send_test_push_to_user(user)
        return Response({
            "success": success > 0,
            "success_count": success,
            "target_user": user.username,
            "message": message
        })


class EmployeeApplicationViewSet(viewsets.ModelViewSet):
    """
    API endpoint for employee recruitment applications.
    Public visitors can submit applications via POST.
    Admins/Managers can list, review, approve, or reject applications.
    """
    queryset = EmployeeApplication.objects.all().order_by('-created_at')
    serializer_class = EmployeeApplicationSerializer
    filter_backends = [DjangoFilterBackend, filters.SearchFilter, filters.OrderingFilter]
    filterset_fields = ['status']
    search_fields = ['full_name', 'nickname', 'phone', 'email', 'nid_number']
    ordering_fields = ['created_at', 'status']

    def get_permissions(self):
        if self.action == 'create':
            return [permissions.AllowAny()]
        return [permissions.IsAuthenticated()]

    def create(self, request, *args, **kwargs):
        data = request.data.copy()
        email = data.get('email', '').strip().lower()
        phone = data.get('phone', '').strip()
        full_name = data.get('full_name', '').strip()
        nid_number = data.get('nid_number', '').strip()
        address = data.get('address', '').strip()
        photo = data.get('photo', '')
        password = data.get('password', '')

        if not full_name or not phone or not email or not nid_number or not address or not password:
            return Response(
                {"error": "Please provide all required fields (Full Name, Phone, Email, NID Number, Address, and Password)."},
                status=status.HTTP_400_BAD_REQUEST
            )

        if len(password) < 6:
            return Response(
                {"error": "Password must be at least 6 characters long."},
                status=status.HTTP_400_BAD_REQUEST
            )

        # Validate photo size (must be strictly under 100KB: 102,400 bytes)
        if photo:
            if len(photo) > 145000:
                return Response(
                    {"error": "Photo exceeds the maximum allowed size of 100KB. Please upload a smaller compressed image under 100KB."},
                    status=status.HTTP_400_BAD_REQUEST
                )

        # Check if email is already registered as an active user
        if User.objects.filter(email__iexact=email).exists():
            return Response(
                {"error": "An employee account with this email address is already registered in the system."},
                status=status.HTTP_400_BAD_REQUEST
            )

        # Check if there is already an unreviewed pending application
        if EmployeeApplication.objects.filter(email__iexact=email, status=EmployeeApplication.Status.PENDING).exists():
            return Response(
                {"error": "You already have an application under review. Our team will verify and approve your request shortly."},
                status=status.HTTP_400_BAD_REQUEST
            )

        application = EmployeeApplication.objects.create(
            full_name=full_name,
            nickname=data.get('nickname', '').strip(),
            phone=phone,
            email=email,
            nid_number=nid_number,
            address=address,
            photo=photo,
            password=password,
            status=EmployeeApplication.Status.PENDING
        )

        return Response({
            "success": True,
            "message": "Your employee application has been submitted successfully! It is pending administrator review.",
            "application_id": application.id
        }, status=status.HTTP_201_CREATED)

    @action(detail=True, methods=['post'])
    def approve(self, request, pk=None):
        """Approves application and creates an active Employee User account."""
        application = self.get_object()

        if application.status == EmployeeApplication.Status.APPROVED:
            return Response({"error": "This application has already been approved."}, status=status.HTTP_400_BAD_REQUEST)

        # Determine unique username
        base_username = (application.nickname or application.full_name.split()[0] or application.email.split('@')[0]).lower()
        base_username = re.sub(r'[^a-z0-9_]', '', base_username)
        if not base_username:
            base_username = 'employee'

        username = base_username
        counter = 1
        while User.objects.filter(username=username).exists():
            username = f"{base_username}{counter}"
            counter += 1

        first_name = application.full_name
        last_name = ''
        name_parts = application.full_name.split(' ', 1)
        if len(name_parts) == 2:
            first_name, last_name = name_parts

        user = User.objects.create(
            username=username,
            email=application.email,
            first_name=first_name,
            last_name=last_name,
            phone=application.phone,
            role=User.Role.EMPLOYEE,
            notes=f"Approved Employee Application #{application.id}\nNID: {application.nid_number}\nAddress: {application.address}",
            is_active=True
        )
        user.set_password(application.password)
        user.save()

        application.status = EmployeeApplication.Status.APPROVED
        application.reviewed_by = request.user
        application.created_user = user
        application.review_notes = request.data.get('notes', 'Approved by administrator.')
        application.save()

        return Response({
            "success": True,
            "message": f"Employee {user.get_full_name() or user.username} approved! Username: {user.username}",
            "user": UserSerializer(user).data
        })

    @action(detail=True, methods=['post'])
    def reject(self, request, pk=None):
        """Rejects employee join application."""
        application = self.get_object()
        application.status = EmployeeApplication.Status.REJECTED
        application.reviewed_by = request.user
        application.review_notes = request.data.get('notes', 'Application rejected by administrator.')
        application.save()

        return Response({
            "success": True,
            "message": "Application has been marked as rejected."
        })


class EmployeeProfileUpdateRequestViewSet(viewsets.ModelViewSet):
    """
    API endpoint for managing employee profile update requests.
    Employees see only their own requests.
    Admins can view all pending requests, approve, or reject them.
    """
    serializer_class = EmployeeProfileUpdateRequestSerializer
    permission_classes = [permissions.IsAuthenticated]
    filter_backends = [DjangoFilterBackend, filters.SearchFilter, filters.OrderingFilter]
    filterset_fields = ['status']
    search_fields = ['user__username', 'first_name', 'last_name', 'email', 'phone']
    ordering_fields = ['created_at', 'status']

    def get_queryset(self):
        user = self.request.user
        is_admin = user.role in [User.Role.ADMIN, User.Role.MANAGER] or user.is_superuser or user.username.lower() in ['jubaer', 'admin']
        if is_admin:
            return EmployeeProfileUpdateRequest.objects.all().order_by('-created_at')
        return EmployeeProfileUpdateRequest.objects.filter(user=user).order_by('-created_at')

    @action(detail=True, methods=['post'])
    def approve(self, request, pk=None):
        """Approves the update request and updates the employee user profile."""
        if not (request.user.role in [User.Role.ADMIN, User.Role.MANAGER] or request.user.is_superuser or request.user.username.lower() in ['jubaer', 'admin']):
            return Response({"error": "Only administrators can approve profile update requests."}, status=status.HTTP_403_FORBIDDEN)

        update_req = self.get_object()
        if update_req.status == EmployeeProfileUpdateRequest.Status.APPROVED:
            return Response({"error": "This update request has already been approved."}, status=status.HTTP_400_BAD_REQUEST)

        user = update_req.user
        if update_req.first_name:
            user.first_name = update_req.first_name
        if update_req.last_name:
            user.last_name = update_req.last_name
        if update_req.email:
            user.email = update_req.email
        if update_req.phone:
            user.phone = update_req.phone
        user.save()

        update_req.status = EmployeeProfileUpdateRequest.Status.APPROVED
        update_req.reviewed_by = request.user
        update_req.review_notes = request.data.get('notes', 'Approved by administrator.')
        update_req.save()

        return Response({
            "success": True,
            "message": f"Profile changes for @{user.username} approved and applied successfully!",
            "request": EmployeeProfileUpdateRequestSerializer(update_req).data
        })

    @action(detail=True, methods=['post'])
    def reject(self, request, pk=None):
        """Rejects the profile update request."""
        if not (request.user.role in [User.Role.ADMIN, User.Role.MANAGER] or request.user.is_superuser or request.user.username.lower() in ['jubaer', 'admin']):
            return Response({"error": "Only administrators can reject profile update requests."}, status=status.HTTP_403_FORBIDDEN)

        update_req = self.get_object()
        update_req.status = EmployeeProfileUpdateRequest.Status.REJECTED
        update_req.reviewed_by = request.user
        update_req.review_notes = request.data.get('notes', 'Profile update rejected by administrator.')
        update_req.save()

        return Response({
            "success": True,
            "message": f"Profile update request for @{update_req.user.username} has been rejected.",
            "request": EmployeeProfileUpdateRequestSerializer(update_req).data
        })


class DeviceSaleRequestViewSet(viewsets.ModelViewSet):
    """
    API endpoint for managing employee device sale requests.
    Employees see only their own requests.
    Admins can view pending requests, confirm the sold amount, approve (creating Sale record & marking device SOLD), or reject.
    """
    serializer_class = DeviceSaleRequestSerializer
    permission_classes = [permissions.IsAuthenticated]
    filter_backends = [DjangoFilterBackend, filters.SearchFilter, filters.OrderingFilter]
    filterset_fields = ['status', 'device']
    search_fields = ['device__imei', 'device__model', 'employee__username', 'customer_name', 'customer_phone']
    ordering_fields = ['created_at', 'status']

    def get_queryset(self):
        user = self.request.user
        is_admin = user.role in [User.Role.ADMIN, User.Role.MANAGER] or user.is_superuser or user.username.lower() in ['jubaer', 'admin']
        if is_admin:
            return DeviceSaleRequest.objects.all().select_related('device', 'employee', 'reviewed_by', 'sale').order_by('-created_at')
        return DeviceSaleRequest.objects.filter(employee=user).select_related('device', 'employee', 'reviewed_by', 'sale').order_by('-created_at')

    @action(detail=True, methods=['post'])
    def approve(self, request, pk=None):
        """
        Admin confirms the sold amount and approves the sale.
        Creates official Sale record, marks device as SOLD, and closes device custody.
        """
        if not (request.user.role in [User.Role.ADMIN, User.Role.MANAGER] or request.user.is_superuser or request.user.username.lower() in ['jubaer', 'admin']):
            return Response({"error": "Only administrators can approve device sale requests."}, status=status.HTTP_403_FORBIDDEN)

        sale_req = self.get_object()
        if sale_req.status == DeviceSaleRequest.Status.APPROVED:
            return Response({"error": "This sale request has already been approved."}, status=status.HTTP_400_BAD_REQUEST)

        data = request.data
        selling_price_raw = data.get('selling_price') or data.get('confirmed_price') or sale_req.proposed_price
        if not selling_price_raw:
            return Response({"error": "Please enter the confirmed Sold Amount (Selling Price)."}, status=status.HTTP_400_BAD_REQUEST)

        try:
            selling_price = Decimal(str(selling_price_raw))
        except Exception:
            return Response({"error": "Invalid sold amount format."}, status=status.HTTP_400_BAD_REQUEST)

        customer_name = (data.get('customer_name') or sale_req.customer_name or '').strip()
        customer_phone = (data.get('customer_phone') or sale_req.customer_phone or '').strip()
        payment_method = data.get('payment_method') or sale_req.payment_method or 'CASH'
        commission_amount = Decimal(str(data.get('commission_amount', '0.00') or '0.00'))
        discount = Decimal(str(data.get('discount', '0.00') or '0.00'))
        notes = data.get('notes') or sale_req.notes

        customer = None
        if customer_name or customer_phone:
            if customer_phone:
                customer, _ = Customer.objects.get_or_create(
                    phone=customer_phone,
                    defaults={'name': customer_name or f"Customer {customer_phone}"}
                )
            elif customer_name:
                customer = Customer.objects.create(name=customer_name)

        device = sale_req.device
        invoice_number = f"INV-{uuid.uuid4().hex[:8].upper()}"

        sale = Sale.objects.create(
            device=device,
            seller=sale_req.employee,
            customer=customer,
            buying_price=device.buying_price or Decimal('0.00'),
            selling_price=selling_price,
            discount=discount,
            commission_amount=commission_amount,
            payment_method=payment_method,
            payment_status='PAID',
            invoice_number=invoice_number,
            notes=notes
        )

        # Update Device status to SOLD
        device.current_status = DeviceStatus.SOLD
        device.save()

        # Update sale_req
        sale_req.status = DeviceSaleRequest.Status.APPROVED
        sale_req.confirmed_price = selling_price
        sale_req.reviewed_by = request.user
        sale_req.sale = sale
        sale_req.review_notes = data.get('review_notes', 'Confirmed and approved by administrator.')
        sale_req.save()

        # Log history
        DeviceHistory.objects.create(
            device=device,
            user=request.user,
            action_type='STATUS_UPDATE',
            old_state='Pending Sale',
            new_state=f"Sale confirmed by @{request.user.username}. Sold by @{sale_req.employee.username} for BDT {selling_price} (Invoice #{invoice_number})."
        )

        # Invalidate dashboard stats and sync cache so client updates immediately
        try:
            cache.clear()
        except Exception:
            pass

        # Trigger real-time push notification to employee
        try:
            notify_employee_sale_result(sale_req, approved=True)
        except Exception:
            pass

        return Response({
            "success": True,
            "message": f"Sale for {device.model} confirmed for BDT {selling_price}! Device is now marked as Sold.",
            "sale": SaleSerializer(sale).data,
            "sale_request": DeviceSaleRequestSerializer(sale_req).data
        })

    @action(detail=True, methods=['post'], url_path='confirm')
    def confirm(self, request, pk=None):
        """
        Alias for approve endpoint for compatibility.
        """
        return self.approve(request, pk)

    @action(detail=True, methods=['post'])
    def reject(self, request, pk=None):
        """
        Rejects sale request and returns device to IN_STOCK.
        """
        if not (request.user.role in [User.Role.ADMIN, User.Role.MANAGER] or request.user.is_superuser or request.user.username.lower() in ['jubaer', 'admin']):
            return Response({"error": "Only administrators can reject device sale requests."}, status=status.HTTP_403_FORBIDDEN)

        sale_req = self.get_object()
        device = sale_req.device

        sale_req.status = DeviceSaleRequest.Status.REJECTED
        sale_req.reviewed_by = request.user
        sale_req.review_notes = request.data.get('review_notes', 'Sale request rejected by administrator.')
        sale_req.save()

        device.current_status = DeviceStatus.IN_STOCK
        device.save()

        DeviceHistory.objects.create(
            device=device,
            user=request.user,
            action_type='STATUS_UPDATE',
            old_state='Pending Sale',
            new_state=f"Sale request rejected by @{request.user.username}. Returned to In Stock."
        )

        # Invalidate dashboard stats and sync cache so client updates immediately
        try:
            cache.clear()
        except Exception:
            pass

        # Trigger real-time push notification to employee
        try:
            notify_employee_sale_result(sale_req, approved=False)
        except Exception:
            pass

        return Response({
            "success": True,
            "message": f"Sale request for {device.imei} rejected. Device returned to In Stock.",
            "sale_request": DeviceSaleRequestSerializer(sale_req).data
        })


class DeviceViewSet(viewsets.ModelViewSet):
    """
    API endpoint for managing device inventory.
    Filter by status, search by IMEI, IMEI2, Serial, Model, MEID.
    Employees are strictly restricted to devices in their own custody.
    """
    serializer_class = DeviceSerializer
    permission_classes = [permissions.IsAuthenticated]
    filter_backends = [DjangoFilterBackend, filters.SearchFilter, filters.OrderingFilter]
    filterset_fields = ['current_status', 'current_shipment', 'is_b2b', 'b2b_shop_name', 'b2b_status', 'b2b_has_issues', 'demo_unit', 'refurbished', 'purchase_country', 'icloud_status']
    search_fields = ['imei', 'imei2', 'serial_number', 'meid', 'model', 'model_description', 'b2b_shop_name']
    ordering_fields = ['created_at', 'updated_at', 'model', 'battery_health']

    def get_queryset(self):
        user = self.request.user
        qs = Device.objects.select_related('current_owner', 'current_shipment').all()
        # If regular employee, only show active in-stock devices assigned to them!
        if user.is_authenticated and user.role == User.Role.EMPLOYEE and not user.is_superuser and user.username not in ['jubaer', 'admin']:
            return qs.filter(current_owner=user).exclude(current_status=DeviceStatus.SOLD)
        return qs

    @action(detail=False, methods=['get'])
    def scan(self, request):
        """Scans IMEI or Barcode and returns matching device details instantly."""
        query = request.query_params.get('code', '').strip()
        if not query:
            return Response({"error": "Missing 'code' query parameter"}, status=status.HTTP_400_BAD_REQUEST)

        qs = self.get_queryset()
        device = qs.filter(imei=query).first() or \
                 qs.filter(imei2=query).first() or \
                 qs.filter(serial_number=query).first() or \
                 qs.filter(meid=query).first()

        if not device:
            return Response({"found": False, "message": "No device matches scanned code in your inventory"}, status=status.HTTP_404_NOT_FOUND)

        serializer = self.get_serializer(device)
        return Response({"found": True, "device": serializer.data})

    @action(detail=True, methods=['post'], url_path='request-sale')
    def request_sale(self, request, pk=None):
        """
        Allows currently assigned employee (or admin) to mark a device as sold and submit it for Admin price confirmation & approval.
        """
        device = self.get_object()
        user = request.user

        # Ensure non-admin user actually owns or is assigned this device
        is_admin = user.role in [User.Role.ADMIN, User.Role.MANAGER] or user.is_superuser or user.username.lower() in ['jubaer', 'admin']
        if not is_admin and device.current_owner != user:
            return Response(
                {"error": "You can only submit sale requests for devices currently in your assigned custody."},
                status=status.HTTP_403_FORBIDDEN
            )

        if device.current_status == DeviceStatus.SOLD:
            return Response(
                {"error": "This device has already been marked as Sold."},
                status=status.HTTP_400_BAD_REQUEST
            )

        if device.current_status == DeviceStatus.PENDING_SALE:
            return Response(
                {"error": "A sale approval request is already pending for this device."},
                status=status.HTTP_400_BAD_REQUEST
            )

        data = request.data
        customer_name = data.get('customer_name', '').strip()
        customer_phone = data.get('customer_phone', '').strip()
        proposed_price = data.get('proposed_price')
        payment_method = data.get('payment_method', 'CASH')
        notes = data.get('notes', '').strip()

        # Create DeviceSaleRequest
        sale_req = DeviceSaleRequest.objects.create(
            device=device,
            employee=user,
            customer_name=customer_name or None,
            customer_phone=customer_phone or None,
            proposed_price=Decimal(str(proposed_price)) if proposed_price else None,
            payment_method=payment_method,
            notes=notes or None,
            status=DeviceSaleRequest.Status.PENDING
        )

        device.current_status = DeviceStatus.PENDING_SALE
        device.save()

        # Log history
        DeviceHistory.objects.create(
            device=device,
            user=user,
            action_type='STATUS_UPDATE',
            old_state='In Stock',
            new_state=f"Marked as sold by @{user.username}. Awaiting admin price confirmation and approval."
        )

        # Trigger real-time push notification to admins
        try:
            notify_admins_new_sale_request(sale_req)
        except Exception:
            pass

        return Response({
            "success": True,
            "message": "Device marked as sold! Sent to Administrator for price confirmation and approval.",
            "sale_request": DeviceSaleRequestSerializer(sale_req).data,
            "device": DeviceSerializer(device, context={'request': request}).data
        })

    @action(detail=True, methods=['post'], url_path='fetch-sickw')
    def fetch_sickw(self, request, pk=None):
        """
        Fetches official Sickw API diagnostic report for this device using service 92, 12, or 103.
        Automatically updates device specs (color, serial, model code/number, purchase date, sim lock)
        and creates a persistent SickwReport record.
        Only Admin / Jubaer can initiate live Sickw API lookups.
        """
        if not (request.user.is_staff or getattr(request.user, 'role', '') == 'ADMIN' or request.user.username.lower() in ['admin', 'jubaer']):
            return Response(
                {"error": "Permission denied: Only administrators can initiate live Sickw API lookups."},
                status=status.HTTP_403_FORBIDDEN
            )

        device = self.get_object()
        service_id = str(request.data.get('service', '103')).strip()

        valid_services = {
            '92': 'Color Only',
            '12': 'Model No & Specs',
            '103': 'Carrier & SIM Lock',
            'demo': 'Demo Test'
        }
        if service_id not in valid_services:
            return Response(
                {"error": f"Invalid service '{service_id}'. Must be 92, 12, or 103."},
                status=status.HTTP_400_BAD_REQUEST
            )

        imei_or_sn = (device.imei or device.serial_number or '').strip()
        if not imei_or_sn:
            return Response(
                {"error": "This device has no IMEI or Serial Number configured."},
                status=status.HTTP_400_BAD_REQUEST
            )

        import os
        import json
        import urllib.request
        import urllib.error
        from apps.sickw.parser import SickwParser

        api_key = os.environ.get('SICKW_API_KEY', 'P0Z-Y5S-1SU-3JW-81N-BHV-9R7-RK1')
        api_url = f"https://sickw.com/api.php?format=beta&key={api_key}&imei={imei_or_sn}&service={service_id}"

        try:
            req = urllib.request.Request(api_url, headers={'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)'})
            with urllib.request.urlopen(req, timeout=35) as resp:
                resp_text = resp.read().decode('utf-8', errors='ignore')
        except Exception as e:
            return Response(
                {"error": f"Failed to connect to Sickw API: {str(e)}"},
                status=status.HTTP_502_BAD_GATEWAY
            )

        raw_result_data = None
        try:
            data = json.loads(resp_text)
            if isinstance(data, dict):
                error_code = data.get('result')
                is_err = data.get('status') == 'error' or (isinstance(error_code, str) and (error_code in ['E01', 'E02', 'R01', 'B01', 'S01', 'S02', 'S03', 'A01', 'A02', 'A03'] or 'R02' in error_code or 'duplicate' in error_code.lower()))
                if is_err:
                    error_map = {
                        'E01': 'IMEI is Wrong! (Failed Luhn checksum)',
                        'E02': 'IMEI or Serial Number is Wrong! (Invalid format/length)',
                        'R01': 'Not Found! (Service offline or IMEI/SN not found)',
                        'R02': 'Duplicate Order: Sickw requires waiting 2 minutes before re-checking this IMEI on the same service.',
                        'B01': 'Low Balance! (Not enough funds on Sickw account)',
                        'S01': 'Service ID is Wrong!',
                        'S02': 'Service ID is Wrong!',
                        'S03': 'This service is not instant!',
                        'A01': 'API KEY is Wrong or IP not whitelisted!',
                        'A02': 'API KEY is Wrong or IP not whitelisted!',
                        'A03': 'API KEY is Wrong or IP not whitelisted!',
                    }
                    if 'duplicate' in str(error_code).lower() or '2 minutes' in str(error_code).lower() or 'R02' in str(error_code):
                        err_msg = 'Duplicate Order: Sickw requires waiting 2 minutes before re-checking this IMEI on the same service. Please wait a minute and try again.'
                    else:
                        err_msg = error_map.get(str(error_code), f"Sickw Error: {error_code}")
                    return Response({"error": err_msg, "code": str(error_code)}, status=status.HTTP_400_BAD_REQUEST)

                raw_result_data = data.get('result')
        except Exception:
            pass

        parsed = {}
        if isinstance(raw_result_data, dict):
            parsed = SickwParser.parse_dict_data(raw_result_data)
            raw_text = "\n".join([f"{k}: {v}" for k, v in raw_result_data.items() if v is not None])
        else:
            raw_text = str(raw_result_data or resp_text)
            parsed = SickwParser.parse(raw_text)

        if not parsed:
            return Response(
                {"error": f"Sickw API returned an empty or unparseable response: {resp_text[:200]}"},
                status=status.HTTP_400_BAD_REQUEST
            )

        color = parsed.get('color')
        model_code = parsed.get('model_code') or parsed.get('model_number')
        serial_number = parsed.get('serial_number')
        purchase_date_str = parsed.get('estimated_purchase_date')
        sim_lock = parsed.get('sim_lock_status')
        carrier = parsed.get('locked_carrier')
        icloud = parsed.get('icloud_lock')
        warranty = parsed.get('warranty_status')
        purchase_country = parsed.get('purchase_country')

        purchase_date = None
        if purchase_date_str:
            try:
                from datetime import datetime
                purchase_date = datetime.strptime(purchase_date_str.strip()[:10], "%Y-%m-%d").date()
            except Exception:
                purchase_date = None

        service_prices = {
            '92': '0.022',
            '12': '0.025',
            '103': '0.060'
        }
        billed_price = None
        if isinstance(data, dict):
            billed_price = data.get('price') or data.get('cost') or data.get('amount')
        if not billed_price:
            billed_price = service_prices.get(service_id, '0.000')

        parsed['price'] = billed_price

        color = str(color)[:100] if color else None
        model_code = str(model_code)[:100] if model_code else None

        report = SickwReport.objects.create(
            device=device,
            service_id=service_id,
            raw_text=raw_text,
            parsed_data=parsed,
            model_description=str(parsed.get('model_description') or device.model_description or '')[:255] or None,
            model=str(parsed.get('model') or device.model or '')[:150] or None,
            imei=device.imei,
            imei2=str(parsed.get('imei2') or device.imei2 or '')[:50] or None,
            meid=str(parsed.get('meid') or device.meid or '')[:50] or None,
            serial_number=str(serial_number or device.serial_number or '')[:100] or None,
            color=color,
            model_code=model_code,
            estimated_purchase_date=purchase_date_str or (str(purchase_date) if purchase_date else None),
            warranty_status=str(warranty or device.warranty_status or '')[:150] or None,
            icloud_lock=str(icloud or device.icloud_status or '')[:100] or None,
            purchase_country=str(purchase_country or device.purchase_country or '')[:100] or None,
            locked_carrier=str(carrier or device.carrier_policy or '')[:150] or None,
            sim_lock_status=str(sim_lock or device.sim_lock_status or '')[:100] or None
        )

        updated_fields = []
        if color and not device.color:
            device.color = str(color)[:50]
            updated_fields.append('color')

        if serial_number and not device.serial_number:
            device.serial_number = serial_number
            updated_fields.append('serial_number')

        if sim_lock:
            device.sim_lock_status = sim_lock
            updated_fields.append('sim_lock_status')

        if carrier and not device.carrier_policy:
            device.carrier_policy = carrier
            updated_fields.append('carrier_policy')

        if icloud:
            device.icloud_status = icloud
            updated_fields.append('icloud_status')

        if warranty:
            device.warranty_status = warranty
            updated_fields.append('warranty_status')

        if purchase_date and not device.estimated_purchase_date:
            device.estimated_purchase_date = purchase_date
            updated_fields.append('estimated_purchase_date')

        if purchase_country and not device.purchase_country:
            device.purchase_country = purchase_country
            updated_fields.append('purchase_country')

        if updated_fields:
            device.save(update_fields=updated_fields + ['updated_at'])

        history_desc = f"Sickw Service {service_id} ({valid_services.get(service_id)}) checked by @{request.user.username}."
        if color: history_desc += f" Color: {color}."
        if model_code: history_desc += f" Model: {model_code}."
        if sim_lock: history_desc += f" SIM: {sim_lock}."

        DeviceHistory.objects.create(
            device=device,
            user=request.user,
            action_type='STATUS_UPDATE',
            new_state=history_desc
        )

        return Response({
            "success": True,
            "message": f"Sickw Service {service_id} check completed successfully!",
            "price": billed_price,
            "report": SickwReportSerializer(report).data,
            "device": DeviceSerializer(device, context={'request': request}).data
        })

    @action(detail=False, methods=['get'], url_path='sickw-balance')
    def sickw_balance(self, request):
        """
        Fetches the live Sickw API account balance in USD.
        Only Admin / Jubaer can view account balance.
        """
        if not (request.user.is_staff or getattr(request.user, 'role', '') == 'ADMIN' or request.user.username.lower() in ['admin', 'jubaer']):
            return Response(
                {"error": "Permission denied: Only administrators can view Sickw account balance."},
                status=status.HTTP_403_FORBIDDEN
            )

        import os
        import urllib.request
        api_key = os.environ.get('SICKW_API_KEY', 'P0Z-Y5S-1SU-3JW-81N-BHV-9R7-RK1')
        api_url = f"https://sickw.com/api.php?key={api_key}&action=balance"

        try:
            req = urllib.request.Request(api_url, headers={'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)'})
            with urllib.request.urlopen(req, timeout=12) as resp:
                resp_text = resp.read().decode('utf-8', errors='ignore').strip()

            balance_str = resp_text
            try:
                val = float(resp_text)
                balance_str = f"{val:.3f}"
            except Exception:
                pass

            return Response({
                "balance": balance_str,
                "currency": "USD",
                "raw": resp_text
            })
        except Exception as e:
            return Response(
                {"error": f"Failed to connect to Sickw balance API: {str(e)}"},
                status=status.HTTP_502_BAD_GATEWAY
            )

    @action(detail=True, methods=['post'], url_path='reset-sickw')
    def reset_sickw(self, request, pk=None):
        """
        Resets all Sickw fetch reports for this device, clearing reports and specs populated by fetch.
        Allows re-fetching services cleanly.
        Only Admin / Jubaer can reset Sickw reports.
        """
        if not (request.user.is_staff or getattr(request.user, 'role', '') == 'ADMIN' or request.user.username.lower() in ['admin', 'jubaer']):
            return Response(
                {"error": "Permission denied: Only administrators can reset Sickw diagnostic reports."},
                status=status.HTTP_403_FORBIDDEN
            )

        device = self.get_object()
        count = device.sickw_reports.count()
        device.sickw_reports.all().delete()

        # Reset specs that were populated by Sickw
        clear_fields = []
        if device.sim_lock_status:
            device.sim_lock_status = None
            clear_fields.append('sim_lock_status')
        if clear_fields:
            device.save(update_fields=clear_fields + ['updated_at'])

        DeviceHistory.objects.create(
            device=device,
            user=request.user if request.user.is_authenticated else None,
            action_type='STATUS_UPDATE',
            new_state=f"Sickw diagnostic data reset ({count} reports removed) by @{request.user.username if request.user.is_authenticated else 'system'}."
        )

        device.refresh_from_db()
        return Response({
            "success": True,
            "message": f"Sickw diagnostic data reset successfully ({count} reports removed).",
            "device": DeviceSerializer(device, context={'request': request}).data
        })

    @action(
        detail=True,
        methods=['post'],
        url_path='upload-photo',
        parser_classes=[MultiPartParser, FormParser, JSONParser]
    )
    def upload_photo(self, request, pk=None):
        """
        Uploads one or multiple device photos to Cloudinary and saves Photo records.
        Restricted to Admin / Manager users.
        """
        user = request.user
        is_admin = user.role in [User.Role.ADMIN, User.Role.MANAGER] or user.is_superuser or user.username.lower() in ['jubaer', 'admin']
        if not is_admin:
            return Response(
                {"error": "Only administrators can upload device photos."},
                status=status.HTTP_403_FORBIDDEN
            )

        device = self.get_object()
        files = request.FILES.getlist('images') or request.FILES.getlist('photos') or request.FILES.getlist('image') or request.FILES.getlist('file')
        if not files and 'image' in request.FILES:
            files = [request.FILES['image']]

        if not files:
            return Response(
                {"error": "No image files provided for upload."},
                status=status.HTTP_400_BAD_REQUEST
            )

        caption = request.data.get('caption', '').strip()
        photo_type = request.data.get('photo_type', 'ABOUT').upper()
        is_primary = request.data.get('is_primary', 'false').lower() in ['true', '1']

        import cloudinary
        import cloudinary.uploader
        from urllib.parse import urlparse
        from django.conf import settings

        # Guarantee Cloudinary credentials are fully configured
        c_url = getattr(settings, 'CLOUDINARY_URL', None) or os.environ.get('CLOUDINARY_URL', 'cloudinary://846937929155231:7QF3PpnoIq204z0XldK0ql2NS_o@pznjjf9y')
        if c_url:
            u = urlparse(c_url)
            cloudinary.config(
                cloud_name=u.hostname,
                api_key=u.username,
                api_secret=u.password,
                secure=True
            )

        uploaded_photos = []
        errors = []
        has_existing = device.photos.exists()

        for idx, file_obj in enumerate(files):
            try:
                if hasattr(file_obj, 'seek'):
                    file_obj.seek(0)
                timestamp = int(timezone.now().timestamp())
                public_id_prefix = f"dev_{device.imei}_{timestamp}_{idx}"
                upload_res = cloudinary.uploader.upload(
                    file_obj,
                    folder=f"gadget_deluxe/devices/{device.imei}",
                    public_id=public_id_prefix,
                    resource_type="image",
                    overwrite=True
                )
                secure_url = upload_res.get('secure_url')
                c_public_id = upload_res.get('public_id')

                clean_photo_type = photo_type if photo_type in dict(Photo.PHOTO_TYPES) else 'ABOUT'

                # If photo(s) with this tag already exist for this device, clean them up to replace with new photo
                old_photos = list(device.photos.filter(photo_type=clean_photo_type))
                was_primary = any(p.is_primary for p in old_photos)
                for old_p in old_photos:
                    if old_p.public_id:
                        try:
                            cloudinary.uploader.destroy(old_p.public_id)
                        except Exception:
                            pass
                    old_p.delete()

                photo_is_primary = False
                if is_primary and idx == 0:
                    device.photos.update(is_primary=False)
                    photo_is_primary = True
                elif (not has_existing or was_primary) and idx == 0:
                    photo_is_primary = True

                photo = Photo.objects.create(
                    device=device,
                    image_url=secure_url,
                    public_id=c_public_id,
                    photo_type=clean_photo_type,
                    caption=caption or (file_obj.name.split('.')[0] if len(files) > 1 else ''),
                    is_primary=photo_is_primary,
                    uploaded_by=user
                )
                uploaded_photos.append(photo)
            except Exception as e:
                errors.append(f"Failed to upload {file_obj.name}: {str(e)}")

        if not uploaded_photos and errors:
            return Response(
                {"error": f"Upload failed: {'; '.join(errors)}"},
                status=status.HTTP_500_INTERNAL_SERVER_ERROR
            )

        DeviceHistory.objects.create(
            device=device,
            user=user,
            action_type='STATUS_UPDATE',
            new_state=f"Uploaded {len(uploaded_photos)} device photo(s) by @{user.username}."
        )

        device.refresh_from_db()
        return Response({
            "success": True,
            "message": f"Successfully uploaded {len(uploaded_photos)} photo(s).",
            "uploaded": DevicePhotoSerializer(uploaded_photos, many=True).data,
            "photos": DevicePhotoSerializer(device.photos.all(), many=True).data,
            "device": DeviceSerializer(device, context={'request': request}).data,
            "errors": errors if errors else None
        }, status=status.HTTP_201_CREATED)

    @action(detail=True, methods=['delete'], url_path=r'photos/(?P<photo_id>\d+)')
    def delete_photo(self, request, pk=None, photo_id=None):
        """
        Deletes a specific photo from Cloudinary and database.
        Restricted to Admin / Manager users.
        """
        user = request.user
        is_admin = user.role in [User.Role.ADMIN, User.Role.MANAGER] or user.is_superuser or user.username.lower() in ['jubaer', 'admin']
        if not is_admin:
            return Response(
                {"error": "Only administrators can delete device photos."},
                status=status.HTTP_403_FORBIDDEN
            )

        device = self.get_object()
        try:
            photo = device.photos.get(id=photo_id)
        except Photo.DoesNotExist:
            return Response({"error": "Photo not found for this device."}, status=status.HTTP_404_NOT_FOUND)

        if photo.public_id:
            try:
                import cloudinary
                import cloudinary.uploader
                from urllib.parse import urlparse
                from django.conf import settings
                c_url = getattr(settings, 'CLOUDINARY_URL', None) or os.environ.get('CLOUDINARY_URL', 'cloudinary://846937929155231:7QF3PpnoIq204z0XldK0ql2NS_o@pznjjf9y')
                if c_url:
                    u = urlparse(c_url)
                    cloudinary.config(
                        cloud_name=u.hostname,
                        api_key=u.username,
                        api_secret=u.password,
                        secure=True
                    )
                cloudinary.uploader.destroy(photo.public_id)
            except Exception as e:
                print(f"Cloudinary destroy error: {e}")

        was_primary = photo.is_primary
        photo.delete()

        if was_primary:
            next_photo = device.photos.order_by('-created_at').first()
            if next_photo:
                next_photo.is_primary = True
                next_photo.save(update_fields=['is_primary'])

        device.refresh_from_db()
        return Response({
            "success": True,
            "message": "Photo deleted successfully.",
            "photos": DevicePhotoSerializer(device.photos.all(), many=True).data,
            "device": DeviceSerializer(device, context={'request': request}).data
        })

    @action(detail=True, methods=['post'], url_path=r'photos/(?P<photo_id>\d+)/set-primary')
    def set_primary_photo(self, request, pk=None, photo_id=None):
        """
        Sets a specific photo as primary for this device.
        """
        user = request.user
        is_admin = user.role in [User.Role.ADMIN, User.Role.MANAGER] or user.is_superuser or user.username.lower() in ['jubaer', 'admin']
        if not is_admin:
            return Response(
                {"error": "Only administrators can set primary device photo."},
                status=status.HTTP_403_FORBIDDEN
            )

        device = self.get_object()
        try:
            photo = device.photos.get(id=photo_id)
        except Photo.DoesNotExist:
            return Response({"error": "Photo not found for this device."}, status=status.HTTP_404_NOT_FOUND)

        device.photos.update(is_primary=False)
        photo.is_primary = True
        photo.save(update_fields=['is_primary'])

        device.refresh_from_db()
        return Response({
            "success": True,
            "message": "Primary photo updated.",
            "photos": DevicePhotoSerializer(device.photos.all(), many=True).data,
            "device": DeviceSerializer(device, context={'request': request}).data
        })

    @action(detail=True, methods=['patch'], url_path=r'assignments/(?P<assignment_id>\d+)')
    def update_assignment(self, request, pk=None, assignment_id=None):
        """
        Updates assigned_date on a specific DeviceAssignment record.
        Restricted to Admin / Manager users.
        """
        user = request.user
        if not _is_admin_user(user):
            return Response(
                {"error": "Only administrators can update device assignment dates."},
                status=status.HTTP_403_FORBIDDEN
            )

        device = self.get_object()
        try:
            assignment = device.assignments.get(id=assignment_id)
        except DeviceAssignment.DoesNotExist:
            return Response(
                {"error": "Assignment record not found for this device."},
                status=status.HTTP_404_NOT_FOUND
            )

        raw_date = request.data.get('assigned_date')
        if not raw_date:
            return Response(
                {"error": "assigned_date is required."},
                status=status.HTTP_400_BAD_REQUEST
            )

        new_dt = _parse_local_date_or_datetime(raw_date)
        if not new_dt:
            return Response(
                {"error": "Invalid assigned_date format. Expected YYYY-MM-DD or ISO datetime."},
                status=status.HTTP_400_BAD_REQUEST
            )

        old_local = timezone.localtime(assignment.assigned_date) if assignment.assigned_date else None
        old_date_str = old_local.strftime('%Y-%m-%d') if old_local else 'None'
        new_date_str = timezone.localtime(new_dt).strftime('%Y-%m-%d')

        assignment.assigned_date = new_dt
        assignment.save(update_fields=['assigned_date', 'updated_at'])

        if old_date_str != new_date_str:
            emp_name = assignment.employee.username if assignment.employee else 'Unknown'
            DeviceHistory.objects.create(
                device=device,
                user=user,
                action_type='ASSIGNMENT',
                old_state=f"Assigned Date ({emp_name}): {old_date_str}",
                new_state=f"Assigned Date ({emp_name}): {new_date_str}"
            )

        device.refresh_from_db()
        return Response({
            "success": True,
            "message": "Assigned date updated successfully.",
            "assignment": DeviceAssignmentSerializer(assignment).data,
            "device": DeviceSerializer(device, context={'request': request}).data
        })

    def perform_create(self, serializer):
        device = serializer.save()
        user = self.request.user if self.request.user.is_authenticated else None

        if device.current_owner:
            DeviceAssignment.objects.create(
                device=device,
                employee=device.current_owner,
                is_active=True,
                notes="Assigned via Mobile App"
            )

        DeviceHistory.objects.create(
            device=device,
            user=user,
            action_type='CREATION',
            new_state=f"Device registered via Mobile App ({device.model} - IMEI: {device.imei})"
        )

    def perform_update(self, serializer):
        # Obtain clean pre-update state from DB directly before serializer writes changes
        db_device = Device.objects.only('current_owner', 'current_status').get(pk=serializer.instance.pk)
        old_owner = db_device.current_owner
        old_status = db_device.current_status
        user = self.request.user if (self.request and self.request.user and self.request.user.is_authenticated) else None

        explicit_status_requested = 'current_status' in self.request.data
        explicit_owner_requested = 'current_owner' in self.request.data

        device = serializer.save()

        # 1. Handle Owner Change & Assignment History Audit
        owner_changed = (old_owner != device.current_owner)
        has_active_assignment = (
            device.current_owner and DeviceAssignment.objects.filter(device=device, employee=device.current_owner, is_active=True).exists()
        )

        if owner_changed or (device.current_owner and not has_active_assignment):
            old_owner_name = old_owner.username if old_owner else "None"

            # Deactivate previous active assignments for other owners
            if device.current_owner:
                DeviceAssignment.objects.filter(device=device, is_active=True).exclude(employee=device.current_owner).update(is_active=False)
                if not has_active_assignment:
                    # Create new active assignment ONLY if not already assigned
                    DeviceAssignment.objects.create(
                        device=device,
                        employee=device.current_owner,
                        is_active=True,
                        notes="Assigned via Web/Mobile App"
                    )
                # Sync seller on existing sales
                Sale.objects.filter(device=device).update(seller=device.current_owner)

                if owner_changed:
                    DeviceHistory.objects.create(
                        device=device,
                        user=user,
                        action_type='ASSIGNMENT',
                        old_state=f"Owner: {old_owner_name}",
                        new_state=f"Assigned to {device.current_owner.username}"
                    )
            else:
                # Unassign all
                DeviceAssignment.objects.filter(device=device, is_active=True).update(is_active=False)
                DeviceHistory.objects.create(
                    device=device,
                    user=user,
                    action_type='ASSIGNMENT',
                    old_state=f"Owner: {old_owner_name}",
                    new_state="Unassigned"
                )

        # 2. Handle Status Change & Activity Timeline Audit
        if explicit_status_requested or old_status != device.current_status:
            old_status_display = dict(DeviceStatus.choices).get(old_status, old_status)
            new_status_display = device.get_current_status_display()

            # If moved away from SOLD (e.g. Refund / Return back to In Stock)
            if old_status == DeviceStatus.SOLD and device.current_status != DeviceStatus.SOLD:
                try:
                    deleted_invoices = list(Sale.objects.filter(device=device).values_list('invoice_number', flat=True))
                    Sale.objects.filter(device=device).delete()
                    invoices_str = f" (Invoice: {', '.join(deleted_invoices)})" if deleted_invoices else ""
                    DeviceHistory.objects.create(
                        device=device,
                        user=user,
                        action_type='STATUS_UPDATE',
                        old_state=f"Sold{invoices_str}",
                        new_state=f"Returned / Refunded to {new_status_display}"
                    )
                except Exception:
                    pass
            else:
                # Always record status update audit event first
                DeviceHistory.objects.create(
                    device=device,
                    user=user,
                    action_type='STATUS_UPDATE',
                    old_state=old_status_display,
                    new_state=new_status_display
                )

            # If moved away from UNDER_REPAIR, complete active repairs
            if old_status == DeviceStatus.UNDER_REPAIR and device.current_status != DeviceStatus.UNDER_REPAIR:
                try:
                    Repair.objects.filter(
                        device=device,
                        status__in=[RepairStatus.IN_PROGRESS, RepairStatus.SENT_TO_CHINA]
                    ).update(
                        status=RepairStatus.COMPLETED,
                        returned_date=timezone.localdate()
                    )
                except Exception:
                    pass

            # If moved TO UNDER_REPAIR, automatically ensure active Repair record exists
            if device.current_status == DeviceStatus.UNDER_REPAIR:
                try:
                    active_repair = Repair.objects.filter(
                        device=device,
                        status__in=[RepairStatus.IN_PROGRESS, RepairStatus.SENT_TO_CHINA]
                    ).first()
                    if not active_repair:
                        Repair.objects.create(
                            device=device,
                            issue_description=device.notes or "Hardware fault / servicing requested from Inventory",
                            sent_date=timezone.localdate(),
                            repair_center="In-House / China Service",
                            status=RepairStatus.IN_PROGRESS,
                            repair_cost=Decimal('0.00'),
                            timeline_log=[{
                                'timestamp': timezone.now().isoformat(),
                                'text': f'Device marked Under Repair by {user.username if user else "System"}',
                                'author': user.username if user else 'System'
                            }]
                        )
                except Exception:
                    pass

        # 3. Handle Selling Price & Sales Record Management
        has_selling_price_in_req = 'selling_price' in self.request.data
        selling_price_raw = self.request.data.get('selling_price')

        if device.current_status == DeviceStatus.SOLD:
            try:
                seller = device.current_owner or user or User.objects.filter(is_superuser=True).first()
                if seller:
                    existing_sale = Sale.objects.filter(device=device).first()
                    buying = device.buying_price if device.buying_price is not None else Decimal('0.00')

                    if selling_price_raw is not None and str(selling_price_raw).strip() != '':
                        sp_dec = Decimal(str(selling_price_raw))
                    elif existing_sale and existing_sale.selling_price is not None:
                        sp_dec = existing_sale.selling_price
                    elif device.buying_price is not None:
                        sp_dec = device.buying_price
                    else:
                        sp_dec = Decimal('0.00')

                    if not existing_sale:
                        invoice_number = f"INV-{timezone.now().strftime('%Y%m%d')}-{uuid.uuid4().hex[:6].upper()}"
                        Sale.objects.create(
                            device=device,
                            customer=None,
                            seller=seller,
                            buying_price=buying,
                            selling_price=sp_dec,
                            discount=Decimal('0.00'),
                            commission_amount=Decimal('0.00'),
                            invoice_number=invoice_number,
                            payment_status='PAID'
                        )
                        DeviceHistory.objects.create(
                            device=device,
                            user=user,
                            action_type='STATUS_UPDATE',
                            new_state=f"Marked as Sold (Invoice: {invoice_number}, Price: BDT {sp_dec})"
                        )
                    else:
                        old_sp = existing_sale.selling_price
                        if selling_price_raw is not None and str(selling_price_raw).strip() != '':
                            existing_sale.selling_price = sp_dec
                        existing_sale.seller = seller
                        existing_sale.save()
                        if old_sp != existing_sale.selling_price:
                            DeviceHistory.objects.create(
                                device=device,
                                user=user,
                                action_type='STATUS_UPDATE',
                                new_state=f"Selling price updated to BDT {existing_sale.selling_price} (Invoice: {existing_sale.invoice_number})"
                            )
            except Exception:
                pass

    @action(detail=True, methods=['post'], url_path='request-sale')
    def request_sale(self, request, pk=None):
        """
        Employee action: Marks device as PENDING_SALE and submits a sale request for Admin approval.
        """
        device = self.get_object()
        user = request.user

        # Validation: Check if device is in valid status to be sold
        if device.current_status == DeviceStatus.SOLD:
            return Response({"error": "Device is already marked as Sold."}, status=status.HTTP_400_BAD_REQUEST)

        # Check if already pending sale
        existing_pending = DeviceSaleRequest.objects.filter(device=device, status=DeviceSaleRequest.Status.PENDING).first()
        if existing_pending:
            return Response({"error": "A sale approval request is already pending for this device."}, status=status.HTTP_400_BAD_REQUEST)

        data = request.data
        proposed_price_raw = data.get('proposed_price') or data.get('selling_price')
        proposed_price = None
        if proposed_price_raw is not None and str(proposed_price_raw).strip() != '':
            try:
                proposed_price = Decimal(str(proposed_price_raw))
            except Exception:
                proposed_price = None

        customer_name = (data.get('customer_name') or '').strip()
        customer_phone = (data.get('customer_phone') or '').strip()
        payment_method = (data.get('payment_method') or 'CASH').upper()
        notes = (data.get('notes') or '').strip()

        # Update device current_status to PENDING_SALE
        old_status = device.current_status
        device.current_status = DeviceStatus.PENDING_SALE
        device.save(update_fields=['current_status', 'updated_at'])

        # Create DeviceSaleRequest
        sale_req = DeviceSaleRequest.objects.create(
            device=device,
            employee=user,
            customer_name=customer_name or None,
            customer_phone=customer_phone or None,
            proposed_price=proposed_price,
            payment_method=payment_method,
            notes=notes or None,
            status=DeviceSaleRequest.Status.PENDING
        )

        price_str = f" (Proposed: BDT {proposed_price})" if proposed_price else ""
        DeviceHistory.objects.create(
            device=device,
            user=user,
            action_type='STATUS_UPDATE',
            old_state=dict(DeviceStatus.choices).get(old_status, old_status),
            new_state=f"Marked as Pending Sale by @{user.username}{price_str}. Awaiting Admin Approval."
        )

        # Trigger real-time push notification to admins
        try:
            notify_admins_new_sale_request(sale_req)
        except Exception:
            pass

        return Response({
            "success": True,
            "message": "Sale approval request submitted! Device status updated to Pending Sale.",
            "device": DeviceSerializer(device).data,
            "sale_request": DeviceSaleRequestSerializer(sale_req).data
        }, status=status.HTTP_201_CREATED)

class ShipmentViewSet(viewsets.ModelViewSet):
    queryset = Shipment.objects.select_related('supplier').prefetch_related('devices').all()
    serializer_class = ShipmentSerializer
    permission_classes = [permissions.IsAuthenticated]
    search_fields = ['tracking_number', 'shipping_company']

    def update(self, request, *args, **kwargs):
        partial = kwargs.pop('partial', False)
        instance = self.get_object()

        supplier_name = request.data.get('supplier_name')
        if supplier_name and str(supplier_name).strip():
            supplier, _ = Supplier.objects.get_or_create(name=str(supplier_name).strip())
            instance.supplier = supplier
            instance.save()

        serializer = self.get_serializer(instance, data=request.data, partial=partial)
        serializer.is_valid(raise_exception=True)
        self.perform_update(serializer)
        return Response(serializer.data)

    @action(detail=False, methods=['post'], url_path='create-batch')
    def create_batch(self, request):
        tracking_number = request.data.get('tracking_number', '').strip()
        supplier_name = request.data.get('supplier_name', '').strip()
        shipping_company = request.data.get('shipping_company', '').strip()
        product_name = request.data.get('product_name', '').strip()
        product_identifier = request.data.get('product_identifier', '').strip()
        variant = request.data.get('variant', '').strip()
        capacity = request.data.get('capacity', '').strip()
        color = request.data.get('color', '').strip()

        try:
            item_price = Decimal(str(request.data.get('item_price', '0.00') or '0.00'))
        except Exception:
            item_price = Decimal('0.00')
        try:
            shipment_fees = Decimal(str(request.data.get('shipment_fees', '0.00') or '0.00'))
        except Exception:
            shipment_fees = Decimal('0.00')
        try:
            discount = Decimal(str(request.data.get('discount', '0.00') or '0.00'))
        except Exception:
            discount = Decimal('0.00')

        if not tracking_number:
            return Response({"error": "Tracking Number is required."}, status=status.HTTP_400_BAD_REQUEST)

        shipment = Shipment.objects.filter(tracking_number=tracking_number).first()
        if shipment and not supplier_name:
            supplier = shipment.supplier
        elif supplier_name:
            supplier, _ = Supplier.objects.get_or_create(name=supplier_name)
        else:
            return Response({"error": "Supplier Name is required for new shipments."}, status=status.HTTP_400_BAD_REQUEST)

        if not shipment:
            shipment = Shipment.objects.create(
                tracking_number=tracking_number,
                supplier=supplier,
                shipping_company=shipping_company or None,
                shipping_cost=Decimal('0.00'),
                discount=discount
            )
        else:
            if supplier_name:
                shipment.supplier = supplier
            if shipping_company:
                shipment.shipping_company = shipping_company
            if discount > 0:
                shipment.discount = discount
            shipment.save()

        # Process product entry if product_name or product_identifier provided
        desc_parts = [product_name, capacity, color]
        model_description = " ".join([p for p in desc_parts if p]).strip()

        created_count = 0
        updated_count = 0

        raw_identifiers = []
        if product_name or product_identifier:
            raw_identifiers = [i.strip() for i in re.split(r'[\r\n,\s]+', product_identifier) if i.strip()]
            if not raw_identifiers and product_name:
                raw_identifiers = ['']

            total_units = len(raw_identifiers) if raw_identifiers else 1
            gross_shipping = shipment_fees * total_units
            net_shipping = max(gross_shipping - discount, Decimal('0.00'))
            effective_unit_shipping = (net_shipping / Decimal(str(total_units))).quantize(Decimal('0.01')) if total_units > 0 else Decimal('0.00')
            total_buying_price = item_price + effective_unit_shipping

            for identifier in raw_identifiers:
                if not identifier and not product_name:
                    continue

                device = None
                if identifier:
                    device = Device.objects.filter(
                        models.Q(imei=identifier) | models.Q(serial_number=identifier)
                    ).first()

                if device:
                    device.current_shipment = shipment
                    if product_name:
                        device.model = product_name
                    if capacity:
                        device.capacity = capacity
                    if color:
                        device.color = color
                    if variant:
                        device.variant = variant
                    if model_description:
                        device.model_description = model_description
                    device.current_status = DeviceStatus.WAITING_SHIPMENT
                    if total_buying_price > 0:
                        device.buying_price = total_buying_price
                    device.save()

                    DeviceHistory.objects.create(
                        device=device,
                        user=request.user if request.user.is_authenticated else None,
                        action_type='UPDATE',
                        new_state=f"Device updated via Shipment #{tracking_number} (Cost: BDT {total_buying_price})"
                    )
                    updated_count += 1
                else:
                    if identifier and (identifier.isdigit() and len(identifier) in [14, 15]):
                        imei_val = identifier
                        sn_val = ""
                    elif identifier:
                        imei_val = f"ID-{identifier}"
                        sn_val = identifier
                    else:
                        imei_val = f"TMP-{uuid.uuid4().hex[:10].upper()}"
                        sn_val = ""

                    if Device.objects.filter(imei=imei_val).exists():
                        imei_val = f"{imei_val}-{shipment.id}"

                    new_device = Device.objects.create(
                        imei=imei_val,
                        serial_number=sn_val,
                        model=product_name or "Standard Device",
                        capacity=capacity or None,
                        color=color or None,
                        variant=variant or None,
                        model_description=model_description or None,
                        buying_price=total_buying_price,
                        current_shipment=shipment,
                        current_status=DeviceStatus.WAITING_SHIPMENT
                    )

                    DeviceHistory.objects.create(
                        device=new_device,
                        user=request.user if request.user.is_authenticated else None,
                        action_type='CREATION',
                        new_state=f"Device registered via Shipment #{tracking_number} (Cost: BDT {total_buying_price})"
                    )
                    created_count += 1

        if shipment_fees > 0:
            dev_count = shipment.devices.count()
            shipment.shipping_cost = shipment_fees * max(dev_count, 1)
            shipment.discount = discount
            shipment.save(update_fields=['shipping_cost', 'discount'])

        serializer = self.get_serializer(shipment)
        return Response({
            "shipment": serializer.data,
            "created_count": created_count,
            "updated_count": updated_count,
            "total_processed": created_count + updated_count
        }, status=status.HTTP_201_CREATED)

class CustomerViewSet(viewsets.ModelViewSet):
    queryset = Customer.objects.all()
    serializer_class = CustomerSerializer
    permission_classes = [permissions.IsAuthenticated]
    search_fields = ['name', 'phone', 'facebook']

class SaleViewSet(viewsets.ModelViewSet):
    queryset = Sale.objects.select_related('device', 'customer', 'seller').prefetch_related('device__repairs', 'device__assignments').all()
    serializer_class = SaleSerializer
    permission_classes = [permissions.IsAuthenticated]
    search_fields = ['invoice_number', 'device__imei', 'customer__name']

    @action(detail=True, methods=['patch'], url_path='update-date')
    def update_date(self, request, pk=None):
        """
        Updates sale_date on a Sale record.
        Restricted to Admin / Manager users.
        """
        if not _is_admin_user(request.user):
            return Response(
                {"error": "Only administrators can update sale dates."},
                status=status.HTTP_403_FORBIDDEN
            )

        sale = self.get_object()
        raw_date = request.data.get('sale_date')
        if not raw_date:
            return Response(
                {"error": "sale_date is required."},
                status=status.HTTP_400_BAD_REQUEST
            )

        new_dt = _parse_local_date_or_datetime(raw_date)
        if not new_dt:
            return Response(
                {"error": "Invalid sale_date format. Expected YYYY-MM-DD or ISO datetime."},
                status=status.HTTP_400_BAD_REQUEST
            )

        old_local = timezone.localtime(sale.sale_date) if sale.sale_date else None
        old_date_str = old_local.strftime('%Y-%m-%d') if old_local else 'None'
        new_date_str = timezone.localtime(new_dt).strftime('%Y-%m-%d')

        sale.sale_date = new_dt
        sale.save(update_fields=['sale_date', 'updated_at'])

        if sale.device_id and old_date_str != new_date_str:
            DeviceHistory.objects.create(
                device=sale.device,
                user=request.user,
                action_type='STATUS_UPDATE',
                old_state=f"Sale Date ({sale.invoice_number}): {old_date_str}",
                new_state=f"Sale Date ({sale.invoice_number}): {new_date_str}"
            )

        sale.refresh_from_db()
        return Response({
            "success": True,
            "message": "Sale date updated successfully.",
            "sale": SaleSerializer(sale).data
        })

class RepairViewSet(viewsets.ModelViewSet):
    serializer_class = RepairSerializer
    permission_classes = [permissions.IsAuthenticated]
    search_fields = ['device__imei', 'issue_description', 'repair_center']

    def get_queryset(self):
        # Auto-sync: Ensure any device currently marked as UNDER_REPAIR has an active repair record
        try:
            under_repair_devices = Device.objects.filter(current_status=DeviceStatus.UNDER_REPAIR)
            for dev in under_repair_devices:
                has_active = Repair.objects.filter(
                    device=dev,
                    status__in=[RepairStatus.IN_PROGRESS, RepairStatus.SENT_TO_CHINA]
                ).exists()
                if not has_active:
                    Repair.objects.create(
                        device=dev,
                        issue_description=dev.notes or "Hardware fault / servicing requested from Inventory",
                        sent_date=timezone.localdate(),
                        repair_center="In-House / China Service",
                        status=RepairStatus.IN_PROGRESS,
                        repair_cost=Decimal('0.00'),
                        timeline_log=[{
                            'timestamp': timezone.now().isoformat(),
                            'text': 'Auto-synced active repair from Inventory status',
                            'author': 'System'
                        }]
                    )
        except Exception:
            pass

        return Repair.objects.select_related('device').annotate(
            status_order=models.Case(
                models.When(status=RepairStatus.IN_PROGRESS, then=models.Value(1)),
                models.When(status=RepairStatus.SENT_TO_CHINA, then=models.Value(2)),
                models.When(status=RepairStatus.UNREPAIRABLE, then=models.Value(3)),
                models.When(status=RepairStatus.COMPLETED, then=models.Value(4)),
                default=models.Value(5),
                output_field=models.IntegerField()
            )
        ).order_by('status_order', '-sent_date', '-created_at')

    def perform_create(self, serializer):
        repair = serializer.save()
        if repair.device and repair.status in [RepairStatus.IN_PROGRESS, RepairStatus.SENT_TO_CHINA]:
            repair.device.current_status = DeviceStatus.UNDER_REPAIR
            repair.device.save()

    def perform_update(self, serializer):
        repair = serializer.save()
        if repair.device:
            if repair.status == RepairStatus.COMPLETED and repair.device.current_status == DeviceStatus.UNDER_REPAIR:
                repair.device.current_status = DeviceStatus.IN_STOCK
                repair.device.save()
            elif repair.status in [RepairStatus.IN_PROGRESS, RepairStatus.SENT_TO_CHINA]:
                repair.device.current_status = DeviceStatus.UNDER_REPAIR
                repair.device.save()

class SickwViewSet(viewsets.ModelViewSet):
    queryset = SickwReport.objects.all()
    serializer_class = SickwReportSerializer
    permission_classes = [permissions.IsAuthenticated]

    def get_queryset(self):
        user = self.request.user
        if not user or not user.is_authenticated:
            return SickwReport.objects.none()
        is_admin = user.is_staff or getattr(user, 'role', '') == 'ADMIN' or user.username.lower() in ['admin', 'jubaer']
        if is_admin:
            return SickwReport.objects.all()
        # For employees: ONLY devices where Service 103 has already been fetched!
        devices_with_103 = SickwReport.objects.filter(service_id='103').values_list('device_id', flat=True)
        return SickwReport.objects.filter(device_id__in=devices_with_103)

class SickwParseAPIView(APIView):
    """API endpoint to parse raw Sickw text payload without saving."""
    permission_classes = [permissions.IsAuthenticated]

    def post(self, request):
        raw_text = request.data.get('raw_text', '')
        if not raw_text:
            return Response({"error": "raw_text payload field is required"}, status=status.HTTP_400_BAD_REQUEST)

        parsed = SickwParser.parse(raw_text)
        return Response({"raw_text": raw_text, "parsed": parsed})

class ExportDevicesCSVView(APIView):
    """Exports device inventory dataset to CSV format."""
    permission_classes = [permissions.IsAuthenticated]

    def get(self, request):
        status_filter = request.GET.get('status')
        filename = "archived_sold_devices.csv" if status_filter == 'SOLD' else "inventory_devices.csv"

        response = HttpResponse(content_type='text/csv')
        response['Content-Disposition'] = f'attachment; filename="{filename}"'

        writer = csv.writer(response)
        writer.writerow([
            'IMEI', 'IMEI2', 'MEID', 'Serial Number', 'Model', 'Model Description',
            'Capacity', 'Color', 'Variant', 'Status', 'Battery Health', 'Assigned To',
            'Buying Price', 'Selling Price', 'Created Date'
        ])

        devices = Device.objects.select_related('current_owner', 'current_shipment').all()
        if status_filter:
            devices = devices.filter(current_status=status_filter)

        for d in devices:
            writer.writerow([
                d.imei,
                d.imei2 or '',
                d.meid or '',
                d.serial_number or '',
                d.model or '',
                d.model_description or '',
                d.capacity or '',
                d.color or '',
                d.variant or '',
                d.get_current_status_display() if hasattr(d, 'get_current_status_display') else d.current_status,
                d.battery_health or '',
                d.current_owner.username if d.current_owner else 'Unassigned',
                str(d.buying_price or ''),
                str(d.selling_price or ''),
                d.created_at.strftime('%Y-%m-%d %H:%M') if d.created_at else ''
            ])

        return response


class DashboardStatsAPIView(APIView):
    """API endpoint returning operational dashboard metrics in real-time with caching."""
    permission_classes = [permissions.IsAuthenticated]

    def get(self, request):
        user = request.user
        cache_key = f"dashboard_stats_{user.id}_{user.role}"
        cached_data = cache.get(cache_key)
        if cached_data is not None:
            return Response(cached_data)

        # If regular employee, return ONLY their personal assigned custody metrics!
        if user.is_authenticated and user.role == User.Role.EMPLOYEE and not user.is_superuser and user.username not in ['jubaer', 'admin']:
            my_devices = Device.objects.filter(current_owner=user).exclude(current_status=DeviceStatus.SOLD)
            my_assigned_count = my_devices.count()

            # 1. Last sold date by this employee
            last_sale = Sale.objects.filter(seller=user).order_by('-sale_date').first()
            last_sold_date = last_sale.sale_date if last_sale and last_sale.sale_date else None

            # 2. Longest held in custody & latest assigned date
            now_date = timezone.localdate()
            longest_held_days = 0
            longest_held_date = None
            latest_assigned_date = None

            assigned_dates = []
            for dev in my_devices:
                assign = dev.assignments.filter(employee=user).order_by('-assigned_date', '-created_at').first()
                if assign and assign.assigned_date:
                    d_date = assign.assigned_date.date() if hasattr(assign.assigned_date, 'date') else assign.assigned_date
                elif dev.received_date_bd:
                    d_date = dev.received_date_bd
                else:
                    d_date = dev.created_at.date() if hasattr(dev.created_at, 'date') else dev.created_at

                if d_date:
                    assigned_dates.append(d_date)

            if assigned_dates:
                oldest_date = min(assigned_dates)
                longest_held_days = max(0, (now_date - oldest_date).days)
                longest_held_date = oldest_date
                latest_assigned_date = max(assigned_dates)

            # 3. Performance rank across all active employees based on sales volume/profit
            month_start = now_date.replace(day=1)
            active_employees = User.objects.filter(role=User.Role.EMPLOYEE, is_active=True).exclude(username__in=['jubaer', 'admin'])
            
            seller_scores = []
            for emp in active_employees:
                month_sales_count = Sale.objects.filter(seller=emp, sale_date__date__gte=month_start).count()
                total_sales_count = Sale.objects.filter(seller=emp).count()
                seller_scores.append({
                    'user_id': emp.id,
                    'username': emp.username,
                    'month_sales': month_sales_count,
                    'total_sales': total_sales_count
                })

            # Sort descending: top seller first
            seller_scores.sort(key=lambda x: (x['month_sales'], x['total_sales']), reverse=True)

            rank = 1
            for idx, s in enumerate(seller_scores):
                if s['user_id'] == user.id or s['username'] == user.username:
                    rank = idx + 1
                    break

            if rank == 1:
                performance = 'Good'
                performance_desc = "You're doing great. Please keep it up!"
            elif rank == 2:
                performance = 'Average'
                performance_desc = "Need to put in more effort"
            else:
                performance = 'Below Average'
                performance_desc = "Hey! Please wake up! Post ASAP"

            payload = {
                'user_role': 'EMPLOYEE',
                'is_admin': False,
                'username': user.username,
                'my_assigned_count': my_assigned_count,
                'last_sold_date': last_sold_date,
                'longest_held_days': longest_held_days,
                'longest_held_date': longest_held_date,
                'latest_assigned_date': latest_assigned_date,
                'performance': performance,
                'performance_desc': performance_desc,
                'performance_rank': rank,
                'total_devices': my_devices.filter(is_b2b=False).count(),
                'in_stock': my_devices.filter(is_b2b=False, current_status=DeviceStatus.IN_STOCK).count(),
                'under_repair': my_devices.filter(is_b2b=False, current_status=DeviceStatus.UNDER_REPAIR).count(),
                'sold': Sale.objects.filter(seller=user).count(),
                'waiting_shipment': 0,
                'returned': 0,
                'total_assets': 0,
                'today_sales': 0,
                'total_sales': 0,
                'today_profit': 0,
                'total_profit': 0,
                'monthly_profit': 0,
                'others_owned': 0,
                'pending_applications_count': 0,
                'pending_sale_requests_count': 0,
            }
            cache.set(cache_key, payload, timeout=20)
            return Response(payload)

        local_today = timezone.localdate()
        month_start = local_today.replace(day=1)

        # Regular Store/Personal Inventory (B2B client devices are excluded from personal inventory counts & assets)
        regular_devices = Device.objects.filter(is_b2b=False)
        total_devices = regular_devices.count()
        in_stock_count = regular_devices.filter(current_status=DeviceStatus.IN_STOCK).count()
        sold_count = regular_devices.filter(current_status=DeviceStatus.SOLD).count()
        waiting_shipment_count = regular_devices.filter(current_status=DeviceStatus.WAITING_SHIPMENT).count()
        repair_count = regular_devices.filter(current_status=DeviceStatus.UNDER_REPAIR).count()
        returned_count = regular_devices.filter(current_status=DeviceStatus.RETURNED).count()

        total_assets = regular_devices.exclude(current_status=DeviceStatus.SOLD).aggregate(total=models.Sum('buying_price'))['total'] or Decimal('0.00')

        # Retail Sales & Profit
        total_sales_qs = Sale.objects.all()
        retail_total_sales = total_sales_qs.aggregate(total=models.Sum('selling_price'))['total'] or Decimal('0.00')
        retail_total_profit = total_sales_qs.aggregate(total=models.Sum('profit'))['total'] or Decimal('0.00')

        today_sales_qs = Sale.objects.filter(sale_date__date=local_today)
        retail_today_sales = today_sales_qs.aggregate(total=models.Sum('selling_price'))['total'] or Decimal('0.00')
        retail_today_profit = today_sales_qs.aggregate(total=models.Sum('profit'))['total'] or Decimal('0.00')

        monthly_sales_qs = Sale.objects.filter(sale_date__date__gte=month_start)
        retail_monthly_profit = monthly_sales_qs.aggregate(total=models.Sum('profit'))['total'] or Decimal('0.00')

        # Realized B2B Delivered Profits (Profit = selling price - buying cost - repair cost)
        b2b_delivered_qs = Device.objects.filter(is_b2b=True, b2b_status='DELIVERED')
        b2b_total_profit = sum([d.b2b_profit for d in b2b_delivered_qs if d.b2b_profit is not None]) or Decimal('0.00')
        b2b_today_profit = sum([d.b2b_profit for d in b2b_delivered_qs.filter(b2b_delivery_date=local_today) if d.b2b_profit is not None]) or Decimal('0.00')
        b2b_monthly_profit = sum([d.b2b_profit for d in b2b_delivered_qs.filter(b2b_delivery_date__gte=month_start) if d.b2b_profit is not None]) or Decimal('0.00')

        total_sales = retail_total_sales
        today_sales = retail_today_sales
        total_profit = retail_total_profit + Decimal(str(round(float(b2b_total_profit), 2)))
        today_profit = retail_today_profit + Decimal(str(round(float(b2b_today_profit), 2)))
        monthly_profit = retail_monthly_profit + Decimal(str(round(float(b2b_monthly_profit), 2)))

        # Devices currently held by other team owners (excluding store owner jubaer and admin, and excluding B2B)
        others_owned_count = Device.objects.filter(
            is_b2b=False,
            current_owner__isnull=False
        ).exclude(
            current_owner__username__in=['jubaer', 'admin']
        ).exclude(
            current_status=DeviceStatus.SOLD
        ).count()

        my_assigned_count = 0
        if request.user.is_authenticated:
            my_assigned_count = Device.objects.filter(
                is_b2b=False,
                current_owner=request.user
            ).exclude(
                current_status=DeviceStatus.SOLD
            ).count()

        pending_applications_count = 0
        pending_sale_requests_count = 0
        if request.user.is_authenticated and (request.user.role in [User.Role.ADMIN, User.Role.MANAGER] or request.user.is_superuser):
            pending_applications_count = EmployeeApplication.objects.filter(
                status=EmployeeApplication.Status.PENDING
            ).count()
            pending_sale_requests_count = DeviceSaleRequest.objects.filter(
                status=DeviceSaleRequest.Status.PENDING
            ).count()

        payload = {
            'user_role': request.user.role if request.user.is_authenticated else 'ADMIN',
            'is_admin': True,
            'total_devices': total_devices,
            'in_stock': in_stock_count,
            'sold': sold_count,
            'waiting_shipment': waiting_shipment_count,
            'under_repair': repair_count,
            'returned': returned_count,
            'total_assets': float(total_assets),
            'today_sales': float(today_sales),
            'total_sales': float(total_sales),
            'today_profit': float(today_profit),
            'total_profit': float(total_profit),
            'monthly_profit': float(monthly_profit),
            'others_owned': others_owned_count,
            'my_assigned_count': my_assigned_count,
            'pending_applications_count': pending_applications_count,
            'pending_sale_requests_count': pending_sale_requests_count,
            'username': request.user.username if request.user.is_authenticated else ''
        }
        cache.set(cache_key, payload, timeout=20)
        return Response(payload)


class SyncStatusAPIView(APIView):
    """
    Ultra-lightweight endpoint returning sync version markers and pending notification counts.
    Consumes less than 100 bytes per request to keep database bandwidth and egress minimal.
    """
    permission_classes = [permissions.IsAuthenticated]

    def get(self, request):
        user = request.user
        cache_key = f"sync_status_{user.id}"
        cached_status = cache.get(cache_key)
        if cached_status is not None:
            return Response(cached_status)

        devices_count = Device.objects.count()
        sales_count = Sale.objects.count()
        
        pending_sale_requests = 0
        pending_applications = 0
        if user.is_authenticated and (user.role in [User.Role.ADMIN, User.Role.MANAGER] or user.is_superuser):
            pending_sale_requests = DeviceSaleRequest.objects.filter(status=DeviceSaleRequest.Status.PENDING).count()
            pending_applications = EmployeeApplication.objects.filter(status=EmployeeApplication.Status.PENDING).count()

        status_data = {
            'v_devices': devices_count,
            'v_sales': sales_count,
            'pending_sale_requests': pending_sale_requests,
            'pending_applications': pending_applications,
            'server_time': timezone.now().isoformat()
        }
        cache.set(cache_key, status_data, timeout=15)
        return Response(status_data)


class AnalyticsStatsAPIView(APIView):
    """
    API endpoint returning comprehensive monthly business analytics,
    best seller performance (consistency, speed to sell, profit),
    monthly investment (devices * buying price), repair costs, and shipping logistics expenses.
    Supports optional ?year=YYYY&month=M query parameters.
    """
    permission_classes = [permissions.IsAuthenticated]

    def get(self, request):
        local_today = timezone.localdate()

        try:
            year = int(request.query_params.get('year', local_today.year))
            month = int(request.query_params.get('month', local_today.month))
            if not (1 <= month <= 12):
                month = local_today.month
        except (ValueError, TypeError):
            year = local_today.year
            month = local_today.month

        # Month boundaries
        last_day = calendar.monthrange(year, month)[1]
        start_date = datetime.date(year, month, 1)
        end_date = datetime.date(year, month, last_day)

        start_dt = timezone.make_aware(datetime.datetime.combine(start_date, datetime.time.min))
        end_dt = timezone.make_aware(datetime.datetime.combine(end_date, datetime.time.max))

        # 1. Monthly Sales & Profit
        sales_qs = Sale.objects.filter(sale_date__gte=start_dt, sale_date__lte=end_dt).select_related('device', 'seller')
        total_sales_count = sales_qs.count()
        total_revenue = sales_qs.aggregate(total=models.Sum('selling_price'))['total'] or Decimal('0.00')
        retail_profit = sales_qs.aggregate(total=models.Sum('profit'))['total'] or Decimal('0.00')

        # 2. Total Investment this month: total self-invested devices added/registered this month * buying price (excluding B2B)
        devices_invested_qs = Device.objects.filter(is_b2b=False, created_at__gte=start_dt, created_at__lte=end_dt)
        total_devices_invested = devices_invested_qs.count()
        total_investment = devices_invested_qs.aggregate(total=models.Sum('buying_price'))['total'] or Decimal('0.00')
        avg_investment_per_device = (
            (total_investment / Decimal(str(total_devices_invested))).quantize(Decimal('0.01'))
            if total_devices_invested > 0 else Decimal('0.00')
        )

        # B2B Client Analytics this month
        b2b_qs = Device.objects.filter(is_b2b=True, created_at__gte=start_dt, created_at__lte=end_dt)
        b2b_total_count = b2b_qs.count()
        b2b_delivered_count = b2b_qs.filter(b2b_status='DELIVERED').count()
        b2b_pending_count = b2b_qs.filter(b2b_status='PENDING_DELIVERY').count()
        b2b_repair_count = b2b_qs.filter(b2b_status='UNDER_REPAIR').count()
        b2b_total_profit = sum([float(d.b2b_profit) for d in b2b_qs.filter(b2b_status='DELIVERED') if d.b2b_profit is not None])
        b2b_profit_dec = Decimal(str(round(b2b_total_profit, 2)))

        # Silently add B2B trade profits into overall business Total Profit
        total_profit = retail_profit + b2b_profit_dec

        # 3. Monthly Repair Costs
        repairs_qs = Repair.objects.filter(
            models.Q(sent_date__gte=start_date, sent_date__lte=end_date) |
            models.Q(created_at__gte=start_dt, created_at__lte=end_dt)
        )
        total_repair_cost = repairs_qs.aggregate(total=models.Sum('repair_cost'))['total'] or Decimal('0.00')
        repair_devices_count = repairs_qs.values('device_id').distinct().count()
        repairs_in_progress = repairs_qs.filter(status=RepairStatus.IN_PROGRESS).count()
        repairs_completed = repairs_qs.filter(status=RepairStatus.COMPLETED).count()

        # 4. Monthly Shipping Costs
        shipments_qs = Shipment.objects.filter(
            models.Q(receive_date__gte=start_date, receive_date__lte=end_date) |
            (models.Q(receive_date__isnull=True) & models.Q(created_at__gte=start_dt, created_at__lte=end_dt))
        ).prefetch_related('devices')
        total_shipping_cost = sum([s.net_shipping_cost for s in shipments_qs]) if shipments_qs else Decimal('0.00')
        shipment_batches_count = shipments_qs.count()
        shipment_devices_count = sum([s.total_devices_count for s in shipments_qs]) if shipments_qs else 0

        # 5. Net Profit (Real Business ROI)
        net_profit = total_profit - total_repair_cost - total_shipping_cost
        roi_percentage = (
            round((float(net_profit) / float(total_investment) * 100), 1)
            if total_investment > Decimal('0.00') else 0.0
        )
        profit_margin = (
            round((float(total_profit) / float(total_revenue) * 100), 1)
            if total_revenue > Decimal('0.00') else 0.0
        )

        # 6. Best Seller Ranking & Team Analytics
        # Who is consistent, takes less time after assigning, generates most profit
        seller_map = {}
        for sale in sales_qs:
            seller = sale.seller
            if not seller:
                continue

            sid = seller.id
            if sid not in seller_map:
                full_name = f"{seller.first_name} {seller.last_name}".strip()
                seller_map[sid] = {
                    'seller_id': sid,
                    'username': seller.username,
                    'display_name': full_name if full_name else seller.username,
                    'units_sold': 0,
                    'total_revenue': Decimal('0.00'),
                    'total_profit': Decimal('0.00'),
                    'sale_days': set(),
                    'turnaround_days_list': []
                }

            seller_map[sid]['units_sold'] += 1
            seller_map[sid]['total_revenue'] += (sale.selling_price or Decimal('0.00'))
            seller_map[sid]['total_profit'] += (sale.profit or Decimal('0.00'))
            if sale.sale_date:
                seller_map[sid]['sale_days'].add(sale.sale_date.date())

            # Calculate turnaround time: days from assignment (or device creation) to sale
            if sale.device:
                # Look for assignment to this seller prior to sale
                assign = sale.device.assignments.filter(
                    employee=seller,
                    assigned_date__lte=sale.sale_date
                ).order_by('-assigned_date').first()

                ref_date = assign.assigned_date if assign else sale.device.created_at
                if ref_date and sale.sale_date:
                    delta_days = (sale.sale_date - ref_date).total_seconds() / 86400.0
                    seller_map[sid]['turnaround_days_list'].append(max(0.0, delta_days))

        sellers_list = []
        for sid, sdata in seller_map.items():
            turnarounds = sdata['turnaround_days_list']
            avg_turnaround = round(sum(turnarounds) / len(turnarounds), 1) if turnarounds else 0.0
            active_days_count = len(sdata['sale_days'])

            # Consistency score: based on spread of active sales days
            consistency_score = min(100, int((active_days_count / max(1, last_day)) * 100 * 2.5) + (sdata['units_sold'] * 4))

            sellers_list.append({
                'seller_id': sid,
                'username': sdata['username'],
                'display_name': sdata['display_name'],
                'units_sold': sdata['units_sold'],
                'total_revenue': float(sdata['total_revenue']),
                'total_profit': float(sdata['total_profit']),
                'avg_turnaround_days': avg_turnaround,
                'active_sale_days': active_days_count,
                'consistency_score': consistency_score
            })

        # Rank by total_profit descending
        sellers_list.sort(key=lambda x: x['total_profit'], reverse=True)
        for idx, seller in enumerate(sellers_list):
            seller['profit_rank'] = idx + 1

        best_seller = sellers_list[0] if sellers_list else None

        # 7. Top Selling Device Models this month
        model_map = {}
        for sale in sales_qs:
            model_name = (sale.device.model if sale.device and sale.device.model else "Unknown Model").strip()
            if model_name not in model_map:
                model_map[model_name] = {
                    'model': model_name,
                    'units_sold': 0,
                    'total_revenue': Decimal('0.00'),
                    'total_profit': Decimal('0.00')
                }
            model_map[model_name]['units_sold'] += 1
            model_map[model_name]['total_revenue'] += (sale.selling_price or Decimal('0.00'))
            model_map[model_name]['total_profit'] += (sale.profit or Decimal('0.00'))

        top_models = sorted(
            [
                {
                    'model': m['model'],
                    'units_sold': m['units_sold'],
                    'total_revenue': float(m['total_revenue']),
                    'total_profit': float(m['total_profit'])
                }
                for m in model_map.values()
            ],
            key=lambda x: x['units_sold'],
            reverse=True
        )[:6]

        # 8. Daily Sales & Profit Timeline for Chart
        daily_trends = []
        for d in range(1, last_day + 1):
            cur_d = datetime.date(year, month, d)
            if cur_d > local_today and year == local_today.year and month == local_today.month:
                break
            day_sales = [s for s in sales_qs if s.sale_date and s.sale_date.date() == cur_d]
            day_rev = sum([s.selling_price or Decimal('0.00') for s in day_sales])
            day_prof = sum([s.profit or Decimal('0.00') for s in day_sales])
            daily_trends.append({
                'date': cur_d.strftime('%b %d'),
                'day': d,
                'sales_count': len(day_sales),
                'revenue': float(day_rev),
                'profit': float(day_prof)
            })

        return Response({
            'selected_year': year,
            'selected_month': month,
            'month_label': datetime.date(year, month, 1).strftime('%B %Y'),
            'summary': {
                'total_profit': float(total_profit),
                'net_profit': float(net_profit),
                'total_revenue': float(total_revenue),
                'total_sales_count': total_sales_count,
                'profit_margin': profit_margin,
                'roi_percentage': roi_percentage,
                'total_investment': float(total_investment),
                'total_devices_invested': total_devices_invested,
                'avg_investment_per_device': float(avg_investment_per_device),
                'total_repair_cost': float(total_repair_cost),
                'repair_devices_count': repair_devices_count,
                'repairs_in_progress': repairs_in_progress,
                'repairs_completed': repairs_completed,
                'total_shipping_cost': float(total_shipping_cost),
                'shipment_batches_count': shipment_batches_count,
                'shipment_devices_count': shipment_devices_count,
                'b2b_total_count': b2b_total_count,
                'b2b_delivered_count': b2b_delivered_count,
                'b2b_pending_count': b2b_pending_count,
                'b2b_repair_count': b2b_repair_count,
                'b2b_total_profit': float(b2b_total_profit)
            },
            'best_seller': best_seller,
            'sellers_ranking': sellers_list,
            'top_models': top_models,
            'daily_trends': daily_trends
        })


class OtherGoodsOrderViewSet(viewsets.ModelViewSet):
    """
    API endpoint for managing Other Goods custom orders (Laptops, AirPods, Gadgets, Cosmetics, etc.)
    with an 8-stage tracking pipeline, payment tracking, and due calculation.
    """
    queryset = OtherGoodsOrder.objects.all()
    serializer_class = OtherGoodsOrderSerializer
    permission_classes = [permissions.IsAuthenticated]
    filter_backends = [DjangoFilterBackend, filters.SearchFilter, filters.OrderingFilter]
    filterset_fields = ['tracking_status', 'category', 'payment_method']
    search_fields = ['order_id', 'customer_name', 'customer_phone', 'product_name', 'tracking_notes', 'product_specs', 'transaction_id']
    ordering_fields = ['order_date', 'created_at', 'updated_at', 'buying_price', 'selling_price', 'product_price', 'payment_amount', 'shipping_cost']
    ordering = ['-created_at']

    def perform_create(self, serializer):
        order = serializer.save()
        if not order.timeline_events:
            order.timeline_events = [{
                'stage': order.tracking_status,
                'stage_display': order.get_tracking_status_display(),
                'timestamp': timezone.now().isoformat(),
                'note': order.tracking_notes or 'Order registered into system'
            }]
            order.save(update_fields=['timeline_events'])

    def perform_update(self, serializer):
        old_order = OtherGoodsOrder.objects.get(pk=serializer.instance.pk)
        old_stage = old_order.tracking_status
        old_payment = old_order.payment_amount
        old_shipping = old_order.shipping_cost
        old_selling = old_order.selling_price

        order = serializer.save()

        # Check if timeline event should be added
        events = list(order.timeline_events or [])
        stage_changed = (old_stage != order.tracking_status)
        payment_changed = (old_payment != order.payment_amount)
        shipping_changed = (old_shipping != order.shipping_cost)
        selling_changed = (old_selling != order.selling_price)

        if stage_changed or payment_changed or shipping_changed or selling_changed:
            note_parts = []
            if stage_changed:
                note_parts.append(f"Stage changed to {order.get_tracking_status_display()}")
            if payment_changed:
                pm_text = f" via {order.get_payment_method_display()}" if order.payment_method else ""
                trx_text = f" (TrxID: {order.transaction_id})" if order.transaction_id else ""
                note_parts.append(f"Payment updated to BDT {order.payment_amount}{pm_text}{trx_text} (Due: BDT {order.due_amount})")
            if shipping_changed:
                note_parts.append(f"Shipping cost updated to BDT {order.shipping_cost}")
            if selling_changed:
                note_parts.append(f"Selling price updated to BDT {order.selling_price}")
            if order.tracking_notes and order.tracking_notes != old_order.tracking_notes:
                note_parts.append(f"Note: {order.tracking_notes}")

            events.append({
                'stage': order.tracking_status,
                'stage_display': order.get_tracking_status_display(),
                'timestamp': timezone.now().isoformat(),
                'note': " | ".join(note_parts) if note_parts else (order.tracking_notes or "Order updated")
            })
            order.timeline_events = events
            order.save(update_fields=['timeline_events'])


class PublicOrderTrackingAPIView(APIView):
    """
    Public unauthenticated API endpoint for customers to track their order status,
    view the 8-stage progress timeline, shipping details, and paid vs due amounts.
    Accepts ?query= or ?order_id= or ?phone=.
    """
    permission_classes = [permissions.AllowAny]

    def get(self, request):
        query = (
            request.query_params.get('query') or
            request.query_params.get('order_id') or
            request.query_params.get('phone') or
            request.query_params.get('q') or ''
        ).strip()

        if not query:
            return Response({
                "found": False,
                "message": "Please provide an Order ID (e.g. OG-2026-XXXX) or Customer Phone Number."
            }, status=status.HTTP_400_BAD_REQUEST)

        # 1. Match exact or prefix Order ID
        orders = OtherGoodsOrder.objects.filter(
            models.Q(order_id__iexact=query) |
            models.Q(order_id__icontains=query) |
            models.Q(customer_phone__iexact=query) |
            models.Q(customer_phone__icontains=query)
        ).order_by('-created_at')

        if not orders.exists():
            return Response({
                "found": False,
                "message": f"No order found matching '{query}'. Please check your Order ID or Phone Number."
            }, status=status.HTTP_404_NOT_FOUND)

        serializer = PublicOrderTrackingSerializer(orders, many=True)
        return Response({
            "found": True,
            "count": orders.count(),
            "orders": serializer.data,
            "order": serializer.data[0]
        }, status=status.HTTP_200_OK)



