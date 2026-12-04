from django.utils import timezone
from rest_framework import status
from rest_framework.test import APITestCase

from apps.accounts.models import User
from apps.inventory.models import Device, DeviceAssignment, DeviceHistory, DeviceStatus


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
