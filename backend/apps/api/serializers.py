from rest_framework import serializers
from apps.accounts.models import User, EmployeeApplication, EmployeeProfileUpdateRequest
from apps.inventory.models import Device, DeviceAssignment, DeviceHistory, Photo, Note, CarrierInformation, Warranty
from apps.shipments.models import Shipment, Supplier
from apps.customers.models import Customer
from apps.sales.models import Sale, DeviceSaleRequest
from apps.repairs.models import Repair
from apps.sickw.models import SickwReport
from apps.orders.models import OtherGoodsOrder

class UserSerializer(serializers.ModelSerializer):
    password = serializers.CharField(write_only=True, required=False, allow_blank=True)
    assigned_devices_count = serializers.SerializerMethodField()

    class Meta:
        model = User
        fields = [
            'id', 'username', 'password', 'email', 'first_name', 'last_name',
            'role', 'phone', 'employee_code', 'notes', 'date_joined', 'assigned_devices_count'
        ]

    def get_assigned_devices_count(self, obj):
        return obj.assigned_devices.exclude(current_status='SOLD').count()

    def create(self, validated_data):
        password = validated_data.pop('password', None)
        user = User.objects.create(**validated_data)
        if password:
            user.set_password(password)
        else:
            user.set_password('GadgetDeluxe123!')
        user.save()
        return user

    def update(self, instance, validated_data):
        password = validated_data.pop('password', None)

        if 'username' in validated_data:
            new_username = (validated_data['username'] or '').strip()
            if not new_username:
                raise serializers.ValidationError({'username': 'Username cannot be empty.'})
            if User.objects.filter(username__iexact=new_username).exclude(pk=instance.pk).exists():
                raise serializers.ValidationError({'username': 'A user with this username already exists.'})
            validated_data['username'] = new_username

        if 'email' in validated_data:
            new_email = (validated_data['email'] or '').strip().lower()
            if new_email and User.objects.filter(email__iexact=new_email).exclude(pk=instance.pk).exists():
                raise serializers.ValidationError({'email': 'A user with this email address already exists.'})
            validated_data['email'] = new_email

        if 'first_name' in validated_data and validated_data['first_name'] is not None:
            validated_data['first_name'] = validated_data['first_name'].strip()
        if 'last_name' in validated_data and validated_data['last_name'] is not None:
            validated_data['last_name'] = validated_data['last_name'].strip()
        if 'phone' in validated_data and validated_data['phone'] is not None:
            validated_data['phone'] = validated_data['phone'].strip()

        if password is not None and password != '':
            if len(password) < 6:
                raise serializers.ValidationError({'password': 'Password must be at least 6 characters long.'})

        for attr, value in validated_data.items():
            setattr(instance, attr, value)

        if password is not None and password != '':
            instance.set_password(password)

        instance.save()
        return instance

class EmployeeProfileUpdateRequestSerializer(serializers.ModelSerializer):
    username = serializers.CharField(source='user.username', read_only=True)
    current_first_name = serializers.CharField(source='user.first_name', read_only=True)
    current_last_name = serializers.CharField(source='user.last_name', read_only=True)
    current_email = serializers.CharField(source='user.email', read_only=True)
    current_phone = serializers.CharField(source='user.phone', read_only=True)
    reviewed_by_username = serializers.CharField(source='reviewed_by.username', read_only=True)

    class Meta:
        model = EmployeeProfileUpdateRequest
        fields = '__all__'

class EmployeeApplicationSerializer(serializers.ModelSerializer):
    reviewed_by_username = serializers.CharField(source='reviewed_by.username', read_only=True)

    class Meta:
        model = EmployeeApplication
        fields = [
            'id', 'full_name', 'nickname', 'phone', 'email',
            'nid_number', 'address', 'photo', 'password', 'status',
            'review_notes', 'reviewed_by', 'reviewed_by_username',
            'created_user', 'created_at', 'updated_at'
        ]
        extra_kwargs = {
            'password': {'write_only': True}
        }

class SupplierSerializer(serializers.ModelSerializer):
    class Meta:
        model = Supplier
        fields = '__all__'

class CustomerSerializer(serializers.ModelSerializer):
    class Meta:
        model = Customer
        fields = '__all__'

class SaleSerializer(serializers.ModelSerializer):
    device_imei = serializers.CharField(source='device.imei', read_only=True)
    device_model = serializers.CharField(source='device.model', read_only=True)
    device_variant = serializers.CharField(source='device.variant', read_only=True)
    device_capacity = serializers.CharField(source='device.capacity', read_only=True)
    device_color = serializers.CharField(source='device.color', read_only=True)
    device_battery_health = serializers.IntegerField(source='device.battery_health', read_only=True, allow_null=True, default=None)
    device_battery_cycle = serializers.IntegerField(source='device.battery_cycle', read_only=True, allow_null=True, default=None)
    customer_name = serializers.CharField(source='customer.name', read_only=True)
    seller_name = serializers.CharField(source='seller.username', read_only=True)
    sold_by = serializers.SerializerMethodField()
    final_price = serializers.SerializerMethodField()
    repair_cost = serializers.SerializerMethodField()

    class Meta:
        model = Sale
        fields = '__all__'
        read_only_fields = ['profit', 'invoice_number']

    def get_sold_by(self, obj):
        if obj.device:
            if obj.device.current_owner:
                return obj.device.current_owner.username
            last_assign = obj.device.assignments.order_by('-assigned_date', '-created_at').first()
            if last_assign and last_assign.employee:
                return last_assign.employee.username
        if obj.seller:
            return obj.seller.username
        return "Unassigned"

    def get_final_price(self, obj):
        return float(obj.selling_price or 0)

    def get_repair_cost(self, obj):
        if not obj.device_id:
            return 0.0
        return sum((float(r.repair_cost or 0) for r in obj.device.repairs.all()), 0.0)


class DeviceSaleRequestSerializer(serializers.ModelSerializer):
    device_imei = serializers.CharField(source='device.imei', read_only=True, allow_null=True, default=None)
    device_model = serializers.CharField(source='device.model', read_only=True, allow_null=True, default=None)
    device_capacity = serializers.CharField(source='device.capacity', read_only=True, allow_null=True, default=None)
    device_color = serializers.CharField(source='device.color', read_only=True, allow_null=True, default=None)
    device_variant = serializers.CharField(source='device.variant', read_only=True, allow_null=True, default=None)
    device_battery_health = serializers.IntegerField(source='device.battery_health', read_only=True, allow_null=True, default=None)
    device_battery_cycle = serializers.IntegerField(source='device.battery_cycle', read_only=True, allow_null=True, default=None)
    device_buying_price = serializers.DecimalField(source='device.buying_price', max_digits=12, decimal_places=2, read_only=True, allow_null=True, default=None)
    employee_username = serializers.CharField(source='employee.username', read_only=True, allow_null=True, default=None)
    employee_name = serializers.SerializerMethodField()
    reviewed_by_username = serializers.CharField(source='reviewed_by.username', read_only=True, allow_null=True, default=None)
    status_display = serializers.CharField(source='get_status_display', read_only=True, allow_null=True, default=None)

    class Meta:
        model = DeviceSaleRequest
        fields = '__all__'

    def get_employee_name(self, obj):
        if obj.employee:
            full = f"{obj.employee.first_name or ''} {obj.employee.last_name or ''}".strip()
            return full if full else obj.employee.username
        return "Unknown"


class RepairSerializer(serializers.ModelSerializer):
    device_imei = serializers.CharField(source='device.imei', read_only=True)
    device_model = serializers.CharField(source='device.model', read_only=True)
    device_color = serializers.CharField(source='device.color', read_only=True)
    device_capacity = serializers.CharField(source='device.capacity', read_only=True)
    device_variant = serializers.CharField(source='device.variant', read_only=True)
    device_is_b2b = serializers.BooleanField(source='device.is_b2b', read_only=True)
    device_b2b_shop_name = serializers.CharField(source='device.b2b_shop_name', read_only=True)
    status_display = serializers.CharField(source='get_status_display', read_only=True)

    class Meta:
        model = Repair
        fields = '__all__'

class SickwReportSerializer(serializers.ModelSerializer):
    class Meta:
        model = SickwReport
        fields = '__all__'

class DeviceAssignmentSerializer(serializers.ModelSerializer):
    employee_username = serializers.CharField(source='employee.username', read_only=True)
    employee_name = serializers.SerializerMethodField()

    class Meta:
        model = DeviceAssignment
        fields = '__all__'

    def get_employee_name(self, obj):
        if obj.employee:
            full = f"{obj.employee.first_name} {obj.employee.last_name}".strip()
            return full if full else obj.employee.username
        return "Unassigned"

class DeviceHistorySerializer(serializers.ModelSerializer):
    user_name = serializers.CharField(source='user.username', read_only=True, default='System')

    class Meta:
        model = DeviceHistory
        fields = '__all__'

class DevicePhotoSerializer(serializers.ModelSerializer):
    url = serializers.SerializerMethodField()
    photo_type_display = serializers.CharField(source='get_photo_type_display', read_only=True)
    uploaded_by_name = serializers.SerializerMethodField()

    class Meta:
        model = Photo
        fields = [
            'id', 'device', 'photo_type', 'photo_type_display',
            'url', 'image_url', 'public_id', 'is_primary',
            'caption', 'created_at', 'uploaded_by_name'
        ]

    def get_url(self, obj):
        try:
            return obj.url or ''
        except Exception:
            return ''

    def get_uploaded_by_name(self, obj):
        try:
            return obj.uploaded_by.username if obj.uploaded_by else 'Admin'
        except Exception:
            return 'Admin'

class DeviceNoteSerializer(serializers.ModelSerializer):
    author_name = serializers.CharField(source='author.username', read_only=True, default='Admin')

    class Meta:
        model = Note
        fields = '__all__'

class DeviceSerializer(serializers.ModelSerializer):
    status_display = serializers.CharField(source='get_current_status_display', read_only=True)
    current_owner_name = serializers.CharField(source='current_owner.username', read_only=True)
    selling_price = serializers.SerializerMethodField()
    shipment_tracking = serializers.CharField(source='current_shipment.tracking_number', read_only=True, default=None)
    shipment_supplier = serializers.CharField(source='current_shipment.supplier.name', read_only=True, default=None)
    shipment_agent = serializers.CharField(source='current_shipment.shipping_company', read_only=True, default=None)
    shipment_receive_date_cn = serializers.DateField(source='current_shipment.receive_date', read_only=True, default=None)
    assigned_date = serializers.SerializerMethodField()

    # B2B calculated fields
    b2b_repair_cost = serializers.SerializerMethodField()
    b2b_profit = serializers.SerializerMethodField()

    # Nested audit & history relations
    assignments = DeviceAssignmentSerializer(many=True, read_only=True)
    history = DeviceHistorySerializer(many=True, read_only=True)
    repairs = RepairSerializer(many=True, read_only=True)
    sales = SaleSerializer(many=True, read_only=True)
    sickw_reports = SickwReportSerializer(many=True, read_only=True)
    device_notes = DeviceNoteSerializer(many=True, read_only=True)
    photos = DevicePhotoSerializer(many=True, read_only=True)
    images = DevicePhotoSerializer(source='photos', many=True, read_only=True)

    class Meta:
        model = Device
        fields = '__all__'

    def to_representation(self, instance):
        data = super().to_representation(instance)
        request = self.context.get('request')
        is_admin = False
        if request and request.user and request.user.is_authenticated:
            is_admin = (
                request.user.is_staff or
                getattr(request.user, 'role', '') == 'ADMIN' or
                request.user.username.lower() in ['admin', 'jubaer']
            )

        if not is_admin:
            # Check if Service 103 has already been fetched for this device
            reports = data.get('sickw_reports') or []
            has_103 = any(str(r.get('service_id')) == '103' for r in reports)
            if not has_103:
                # If this is not fetched from admin/jubaer side, employee should not see anything about it
                data['sickw_reports'] = []
                data['sim_lock_status'] = None
                data['carrier_policy'] = None
            else:
                # Employee can see it, but strip sensitive billing prices
                cleaned_reports = []
                for r in reports:
                    r_copy = dict(r)
                    if isinstance(r_copy.get('parsed_data'), dict):
                        parsed_copy = dict(r_copy['parsed_data'])
                        parsed_copy.pop('price', None)
                        r_copy['parsed_data'] = parsed_copy
                    cleaned_reports.append(r_copy)
                data['sickw_reports'] = cleaned_reports
        return data

    def get_assigned_date(self, obj):
        try:
            if obj.current_owner:
                assignment = obj.assignments.filter(employee=obj.current_owner).order_by('-assigned_date', '-created_at').first()
                if assignment and assignment.assigned_date:
                    return assignment.assigned_date
            last_assign = obj.assignments.order_by('-assigned_date', '-created_at').first()
            if last_assign and last_assign.assigned_date:
                return last_assign.assigned_date
            return obj.received_date_bd or obj.created_at
        except Exception:
            return obj.received_date_bd or obj.created_at

    def get_selling_price(self, obj):
        try:
            if obj.is_b2b and obj.b2b_selling_price is not None:
                return float(obj.b2b_selling_price)
            if obj.current_status != 'SOLD':
                return None
            sale = obj.sales.order_by('-sale_date').first()
            if sale and sale.selling_price is not None:
                return float(sale.selling_price)
            return None
        except Exception:
            return None

    def get_b2b_repair_cost(self, obj):
        try:
            costs = obj.repairs.aggregate(total=models.Sum('repair_cost'))['total']
            return float(costs or 0.0)
        except Exception:
            return 0.0

    def get_b2b_profit(self, obj):
        try:
            if not obj.is_b2b or obj.b2b_selling_price is None:
                return None
            selling = float(obj.b2b_selling_price or 0)
            buying = float(obj.buying_price or 0)
            repairs = self.get_b2b_repair_cost(obj)
            return round(selling - buying - repairs, 2)
        except Exception:
            return None

    def to_representation(self, instance):
        data = super().to_representation(instance)
        request = self.context.get('request')
        user = getattr(request, 'user', None)
        if user and user.is_authenticated:
            is_admin = user.role == User.Role.ADMIN or user.is_superuser or user.username in ['jubaer', 'admin']
            if not is_admin:
                # Sanitize confidential business financials & supplier details for employees
                data['buying_price'] = None
                data['selling_price'] = None
                data['b2b_selling_price'] = None
                data['b2b_repair_cost'] = None
                data['b2b_profit'] = None
                data['shipment_supplier'] = None
                data['shipment_agent'] = None
                data['shipment_tracking'] = None
                data['shipment_receive_date_cn'] = None
                data['sales'] = []
                data['device_notes'] = []
        return data

class ShipmentSerializer(serializers.ModelSerializer):
    supplier_name = serializers.SerializerMethodField()
    devices_count = serializers.SerializerMethodField()
    pending_devices_count = serializers.SerializerMethodField()
    received_devices_count = serializers.SerializerMethodField()
    is_archived = serializers.SerializerMethodField()
    unit_shipping_cost = serializers.SerializerMethodField()
    net_shipping_cost = serializers.SerializerMethodField()

    class Meta:
        model = Shipment
        fields = '__all__'

    def get_supplier_name(self, obj):
        try:
            return obj.supplier.name if obj.supplier else "Unknown"
        except Exception:
            return "Unknown"

    def get_devices_count(self, obj):
        try:
            return obj.total_devices_count
        except Exception:
            return 0

    def get_pending_devices_count(self, obj):
        try:
            return obj.devices.filter(current_status='WAITING_SHIPMENT').count()
        except Exception:
            return 0

    def get_received_devices_count(self, obj):
        try:
            return obj.devices.exclude(current_status='WAITING_SHIPMENT').count()
        except Exception:
            return 0

    def get_is_archived(self, obj):
        try:
            count = obj.total_devices_count
            if count == 0:
                return False
            # When all devices are marked as In Stock or received (none are WAITING_SHIPMENT)
            return obj.devices.filter(current_status='WAITING_SHIPMENT').count() == 0
        except Exception:
            return False

    def get_unit_shipping_cost(self, obj):
        try:
            val = obj.unit_shipping_cost
            return str(val) if val is not None else "0.00"
        except Exception:
            return "0.00"

    def get_net_shipping_cost(self, obj):
        try:
            val = obj.net_shipping_cost
            return str(val) if val is not None else "0.00"
        except Exception:
            return "0.00"

class OtherGoodsOrderSerializer(serializers.ModelSerializer):
    order_id = serializers.CharField(required=False, allow_blank=True)
    stage = serializers.CharField(source='tracking_status', required=False)
    stage_display = serializers.CharField(source='get_tracking_status_display', read_only=True)
    tracking_status_display = serializers.CharField(source='get_tracking_status_display', read_only=True)
    category_display = serializers.CharField(source='get_category_display', read_only=True)
    payment_method_display = serializers.CharField(source='get_payment_method_display', read_only=True)
    product_description = serializers.CharField(source='product_specs', required=False, allow_blank=True, allow_null=True)
    estimated_delivery = serializers.DateField(source='estimated_delivery_date', required=False, allow_null=True)
    actual_delivery = serializers.DateField(source='actual_delivery_date', required=False, allow_null=True)
    total_cost = serializers.DecimalField(max_digits=12, decimal_places=2, read_only=True)
    profit = serializers.DecimalField(max_digits=12, decimal_places=2, read_only=True)
    total_amount = serializers.DecimalField(max_digits=12, decimal_places=2, read_only=True)
    due_amount = serializers.DecimalField(max_digits=12, decimal_places=2, read_only=True)
    payment_status = serializers.CharField(read_only=True)

    class Meta:
        model = OtherGoodsOrder
        fields = '__all__'

class PublicOrderTrackingSerializer(serializers.ModelSerializer):
    stage = serializers.CharField(source='tracking_status', read_only=True)
    stage_display = serializers.CharField(source='get_tracking_status_display', read_only=True)
    tracking_status_display = serializers.CharField(source='get_tracking_status_display', read_only=True)
    category_display = serializers.CharField(source='get_category_display', read_only=True)
    payment_method_display = serializers.CharField(source='get_payment_method_display', read_only=True)
    product_description = serializers.CharField(source='product_specs', read_only=True)
    estimated_delivery = serializers.DateField(source='estimated_delivery_date', read_only=True)
    actual_delivery = serializers.DateField(source='actual_delivery_date', read_only=True)
    total_amount = serializers.DecimalField(max_digits=12, decimal_places=2, read_only=True)
    due_amount = serializers.DecimalField(max_digits=12, decimal_places=2, read_only=True)
    payment_status = serializers.CharField(read_only=True)

    class Meta:
        model = OtherGoodsOrder
        fields = [
            'order_id',
            'customer_name',
            'customer_phone',
            'customer_address',
            'product_name',
            'category',
            'category_display',
            'product_specs',
            'product_description',
            'selling_price',
            'shipping_cost',
            'total_amount',
            'payment_amount',
            'due_amount',
            'payment_status',
            'payment_method',
            'payment_method_display',
            'transaction_id',
            'order_date',
            'payment_date',
            'estimated_delivery_date',
            'estimated_delivery',
            'actual_delivery_date',
            'actual_delivery',
            'tracking_status',
            'tracking_status_display',
            'stage',
            'stage_display',
            'carrier_tracking_number',
            'tracking_notes',
            'timeline_events',
            'created_at',
            'updated_at'
        ]
