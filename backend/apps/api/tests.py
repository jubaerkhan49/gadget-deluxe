import datetime
from decimal import Decimal
from django.utils import timezone
from rest_framework import status
from rest_framework.test import APITestCase

from apps.accounts.models import User
from apps.inventory.models import Device, DeviceAssignment, DeviceHistory, DeviceStatus
from apps.repairs.models import Repair
from apps.sales.models import Sale


class AssignmentDateAndEmployeeUpdateAPITests(APITestCase):
    def setUp(self):
        self.admin, _ = User.objects.get_or_create(
            username='jubaer',
            defaults={
                'email': 'jubaer@example.com',
                'role': User.Role.ADMIN,
                'is_staff': True,
                'is_superuser': True,
            },
        )
        self.admin.set_password('AdminPassword123')
        self.admin.role = User.Role.ADMIN
        self.admin.is_staff = True
        self.admin.is_superuser = True
        self.admin.save()

        self.employee = User.objects.create_user(
            username='test_emp_1',
            email='test_emp_1@example.com',
            first_name='Test',
            last_name='Employee',
            phone='01321814006',
            password='OldPassword123',
            role=User.Role.EMPLOYEE,
        )
        self.other_employee = User.objects.create_user(
            username='test_emp_2',
            email='test_emp_2@example.com',
            password='Password123',
            role=User.Role.EMPLOYEE,
        )
        self.device = Device.objects.create(
            imei='352049102938499',
            model='iPhone 15 Pro Max',
            current_status=DeviceStatus.IN_STOCK,
            current_owner=self.employee,
        )
        self.assignment = DeviceAssignment.objects.create(
            device=self.device,
            employee=self.employee,
            is_active=True,
            notes='Assigned via Web/Mobile App',
        )

    def test_admin_can_update_assignment_date(self):
        self.client.force_authenticate(user=self.admin)
        url = f'/api/devices/{self.device.id}/assignments/{self.assignment.id}/'
        resp = self.client.patch(url, {'assigned_date': '2026-11-15'}, format='json')

        self.assertEqual(resp.status_code, status.HTTP_200_OK)
        self.assignment.refresh_from_db()
        local_dt = timezone.localtime(self.assignment.assigned_date)
        self.assertEqual(local_dt.strftime('%Y-%m-%d'), '2026-11-15')
        self.assertTrue(
            DeviceHistory.objects.filter(device=self.device, action_type='ASSIGNMENT').exists()
        )
        self.assertTrue(
            resp.data['device']['assignments'][0]['assigned_date'].startswith('2026-11-15')
        )

    def test_employee_cannot_update_assignment_date(self):
        self.client.force_authenticate(user=self.employee)
        url = f'/api/devices/{self.device.id}/assignments/{self.assignment.id}/'
        resp = self.client.patch(url, {'assigned_date': '2026-11-15'}, format='json')
        self.assertEqual(resp.status_code, status.HTTP_403_FORBIDDEN)

    def test_invalid_assignment_date_rejected(self):
        self.client.force_authenticate(user=self.admin)
        url = f'/api/devices/{self.device.id}/assignments/{self.assignment.id}/'
        resp = self.client.patch(url, {'assigned_date': 'not-a-date'}, format='json')
        self.assertEqual(resp.status_code, status.HTTP_400_BAD_REQUEST)

    def test_admin_can_update_employee_info_and_password(self):
        self.client.force_authenticate(user=self.admin)
        url = f'/api/users/{self.employee.id}/'
        resp = self.client.patch(
            url,
            {
                'username': 'ashraf_updated',
                'first_name': 'Ashraf',
                'last_name': 'Khan',
                'email': 'ashraf.new@example.com',
                'phone': '01700000000',
                'role': User.Role.MANAGER,
                'password': 'NewPassword456',
            },
            format='json',
        )

        self.assertEqual(resp.status_code, status.HTTP_200_OK)
        self.employee.refresh_from_db()
        self.assertEqual(self.employee.username, 'ashraf_updated')
        self.assertEqual(self.employee.last_name, 'Khan')
        self.assertEqual(self.employee.email, 'ashraf.new@example.com')
        self.assertEqual(self.employee.phone, '01700000000')
        self.assertEqual(self.employee.role, User.Role.MANAGER)
        self.assertTrue(self.employee.check_password('NewPassword456'))

    def test_blank_password_preserves_existing_password(self):
        self.client.force_authenticate(user=self.admin)
        url = f'/api/users/{self.employee.id}/'
        resp = self.client.patch(
            url,
            {'email': 'ashraf2@example.com', 'password': ''},
            format='json',
        )
        self.assertEqual(resp.status_code, status.HTTP_200_OK)
        self.employee.refresh_from_db()
        self.assertEqual(self.employee.email, 'ashraf2@example.com')
        self.assertTrue(self.employee.check_password('OldPassword123'))

    def test_duplicate_username_rejected_on_employee_update(self):
        self.client.force_authenticate(user=self.admin)
        url = f'/api/users/{self.employee.id}/'
        resp = self.client.patch(url, {'username': 'test_emp_2'}, format='json')
        self.assertEqual(resp.status_code, status.HTTP_400_BAD_REQUEST)

    def test_employee_cannot_update_other_user(self):
        self.client.force_authenticate(user=self.employee)
        url = f'/api/users/{self.other_employee.id}/'
        resp = self.client.patch(url, {'email': 'hacked@example.com'}, format='json')
        self.assertEqual(resp.status_code, status.HTTP_403_FORBIDDEN)

    def test_primary_admin_username_and_role_protected(self):
        self.client.force_authenticate(user=self.admin)
        url = f'/api/users/{self.admin.id}/'
        resp = self.client.patch(url, {'username': 'other_admin'}, format='json')
        self.assertEqual(resp.status_code, status.HTTP_400_BAD_REQUEST)

    def test_sale_serializer_includes_repair_cost(self):
        device_with_repair = Device.objects.create(
            imei='352049102938500',
            model='iPhone 15',
            current_status=DeviceStatus.SOLD,
            buying_price=Decimal('30000.00'),
        )
        Repair.objects.create(
            device=device_with_repair,
            issue_description='Battery replacement',
            sent_date=datetime.date(2026, 12, 1),
            repair_cost=Decimal('2500.00'),
            repair_center='Lab',
        )
        sale_with_repair = Sale.objects.create(
            device=device_with_repair,
            seller=self.employee,
            buying_price=Decimal('30000.00'),
            selling_price=Decimal('40000.00'),
            invoice_number='INV-TEST-REPAIR',
        )
        sale_without_repair = Sale.objects.create(
            device=self.device,
            seller=self.employee,
            buying_price=Decimal('30000.00'),
            selling_price=Decimal('40000.00'),
            invoice_number='INV-TEST-NOREPAIR',
        )

        self.client.force_authenticate(user=self.admin)
        resp = self.client.get('/api/sales/')
        self.assertEqual(resp.status_code, status.HTTP_200_OK)
        rows = resp.data.get('results', resp.data)
        by_id = {row['id']: row for row in rows}
        self.assertEqual(by_id[sale_with_repair.id]['repair_cost'], 2500.0)
        self.assertEqual(by_id[sale_without_repair.id]['repair_cost'], 0.0)

    def test_admin_can_update_sale_date_and_employee_cannot(self):
        sale = Sale.objects.create(
            device=self.device,
            seller=self.employee,
            buying_price=Decimal('30000.00'),
            selling_price=Decimal('40000.00'),
            invoice_number='INV-TEST-DATE',
        )
        url = f'/api/sales/{sale.id}/update-date/'

        self.client.force_authenticate(user=self.employee)
        forbidden_resp = self.client.patch(url, {'sale_date': '2026-11-20'}, format='json')
        self.assertEqual(forbidden_resp.status_code, status.HTTP_403_FORBIDDEN)

        self.client.force_authenticate(user=self.admin)
        ok_resp = self.client.patch(url, {'sale_date': '2026-11-20'}, format='json')
        self.assertEqual(ok_resp.status_code, status.HTTP_200_OK)
        sale.refresh_from_db()
        self.assertEqual(timezone.localtime(sale.sale_date).strftime('%Y-%m-%d'), '2026-11-20')
        self.assertTrue(ok_resp.data['sale']['sale_date'].startswith('2026-11-20'))
