import React, { useState, useEffect, useContext } from 'react';
import { useSmartPolling } from '../../utils/useSmartPolling';
import { Outlet, useNavigate, useLocation } from 'react-router-dom';
import {
  Box,
  Drawer,
  AppBar,
  Toolbar,
  Typography,
  List,
  ListItem,
  ListItemButton,
  ListItemIcon,
  ListItemText,
  IconButton,
  Button,
  Menu,
  MenuItem,
  Avatar,
  Divider,
  useTheme,
  useMediaQuery,
  Tooltip,
  Badge
} from '@mui/material';

import DashboardIcon from '@mui/icons-material/Dashboard';
import PhoneAndroidIcon from '@mui/icons-material/PhoneAndroid';
import LocalShippingIcon from '@mui/icons-material/LocalShipping';
import ReceiptLongIcon from '@mui/icons-material/ReceiptLong';
import MenuIcon from '@mui/icons-material/Menu';
import Brightness4Icon from '@mui/icons-material/Brightness4';
import Brightness7Icon from '@mui/icons-material/Brightness7';
import AddIcon from '@mui/icons-material/Add';
import LogoutIcon from '@mui/icons-material/Logout';
import BuildIcon from '@mui/icons-material/Build';
import PersonAddIcon from '@mui/icons-material/PersonAdd';
import LockResetIcon from '@mui/icons-material/LockReset';
import PeopleIcon from '@mui/icons-material/People';
import ArchiveIcon from '@mui/icons-material/Inventory2';
import InsightsIcon from '@mui/icons-material/Insights';
import NotificationImportantIcon from '@mui/icons-material/NotificationImportant';
import NotificationsIcon from '@mui/icons-material/Notifications';
import NotificationsActiveIcon from '@mui/icons-material/NotificationsActive';
import StorefrontIcon from '@mui/icons-material/Storefront';
import ShoppingBagIcon from '@mui/icons-material/ShoppingBag';

import PersonOutlineIcon from '@mui/icons-material/PersonOutline';
import { useAuth } from '../../context/AuthContext';
import { ColorModeContext } from '../../App';
import { deviceApi, saleApi } from '../../api/client';
import { apiCache } from '../../utils/apiCache';
import { computeStaffAlerts } from '../../utils/staffAlerts';
import AddDeviceDialog from '../../dialogs/AddDeviceDialog';
import AddShipmentDialog from '../../dialogs/AddShipmentDialog';
import AddOwnerDialog from '../../dialogs/AddOwnerDialog';
import ChangePasswordDialog from '../../dialogs/ChangePasswordDialog';
import ManageEmployeesDialog from '../../dialogs/ManageEmployeesDialog';
import UpdateProfileDialog from '../../dialogs/UpdateProfileDialog';
import AdminCopilotDrawer from '../../dialogs/AdminCopilotDrawer';
import AutoAwesomeIcon from '@mui/icons-material/AutoAwesome';

const DRAWER_WIDTH = 250;

const NAV_ITEMS = [
  { text: 'Dashboard', path: '/dashboard', icon: <DashboardIcon /> },
  { text: 'Analytics', path: '/analytics', icon: <InsightsIcon /> },
  { text: 'Inventory', path: '/inventory', icon: <PhoneAndroidIcon /> },
  { text: 'B2B', path: '/b2b', icon: <StorefrontIcon /> },
  { text: 'Other Goods', path: '/other-goods', icon: <ShoppingBagIcon /> },
  { text: 'Shipments', path: '/shipments', icon: <LocalShippingIcon /> },
  { text: 'Sales', path: '/sales', icon: <ReceiptLongIcon /> },
  { text: 'Repairs', path: '/repairs', icon: <BuildIcon /> },
  { text: 'Archive', path: '/archive', icon: <ArchiveIcon /> }
];

export default function MainLayout() {
  const theme = useTheme();
  const isMobile = useMediaQuery(theme.breakpoints.down('md'));
  const colorMode = useContext(ColorModeContext);
  const { user, logout, isAdmin, isDemo } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();

  const toAppPath = (path) => {
    if (!isDemo) return path;
    if (path === '/dashboard') return '/demo';
    return `/demo${path}`;
  };

  const [mobileOpen, setMobileOpen] = useState(false);
  const [userMenuAnchor, setUserMenuAnchor] = useState(null);
  const [showAddDevice, setShowAddDevice] = useState(false);
  const [showAddShipment, setShowAddShipment] = useState(false);
  const [showAddOwner, setShowAddOwner] = useState(false);
  const [showChangePassword, setShowChangePassword] = useState(false);
  const [showUpdateProfile, setShowUpdateProfile] = useState(false);
  const [showManageEmployees, setShowManageEmployees] = useState(false);
  const [copilotOpen, setCopilotOpen] = useState(false);

  // Global hotkey Ctrl+J to toggle AI Copilot (Admin only)
  useEffect(() => {
    if (!isAdmin) return;
    const handleKeyDown = (e) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'j') {
        e.preventDefault();
        setCopilotOpen(prev => !prev);
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isAdmin]);

  const cachedDevices = apiCache.get('/api/devices/');
  const cachedSales = apiCache.get('/api/sales/');
  const [devices, setDevices] = useState(() => cachedDevices?.results || cachedDevices || []);
  const [sales, setSales] = useState(() => cachedSales?.results || cachedSales || []);

  const fetchAlertsData = async () => {
    try {
      const [devsRes, salesRes] = await Promise.all([
        deviceApi.getAll(),
        saleApi.getAll()
      ]);
      const freshDevs = devsRes.data.results || devsRes.data || [];
      const freshSales = salesRes.data.results || salesRes.data || [];
      setDevices(freshDevs);
      setSales(freshSales);
    } catch (e) {}
  };

  React.useEffect(() => {
    if (!isAdmin) {
      fetchAlertsData();
    }
  }, [isAdmin]);

  useSmartPolling(() => {
    if (!isAdmin) {
      fetchAlertsData();
    }
  }, 30000, !isAdmin);

  const { totalAlertCount: staffAlertCount } = computeStaffAlerts(devices, sales, user);

  const handleDrawerToggle = () => {
    setMobileOpen(!mobileOpen);
  };

  const visibleNavItems = isAdmin
    ? NAV_ITEMS
    : [
        { text: 'Assigned Devices', path: '/dashboard', icon: <PhoneAndroidIcon /> },
        { text: 'Sale Analytics', path: '/staff-analytics', icon: <InsightsIcon /> },
        {
          text: 'Notifications',
          path: '/notifications',
          icon: (
            <Badge badgeContent={staffAlertCount} color="error" max={99}>
              <NotificationImportantIcon />
            </Badge>
          )
        }
      ];

  const drawerContent = (
    <Box sx={{ height: '100%', display: 'flex', flexDirection: 'column' }}>
      {/* Brand Header */}
      <Box
        onClick={() => navigate(toAppPath('/dashboard'))}
        sx={{
          p: 2.5,
          display: 'flex',
          alignItems: 'center',
          gap: 1.5,
          cursor: 'pointer',
          '&:hover': { opacity: 0.9 }
        }}
      >
        <Box
          sx={{
            width: 40,
            height: 40,
            borderRadius: 2.5,
            background: 'linear-gradient(135deg, #3B82F6 0%, #1D4ED8 100%)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            color: '#fff',
            boxShadow: '0 4px 14px rgba(37, 99, 235, 0.4)'
          }}
        >
          <PhoneAndroidIcon fontSize="small" />
        </Box>
        <Box>
          <Typography variant="h6" sx={{ fontWeight: 800, lineHeight: 1.1, letterSpacing: '-0.5px' }}>
            Gadget Deluxe
          </Typography>
          <Typography variant="caption" color="text.secondary" sx={{ fontWeight: 600 }}>
            {isAdmin ? 'Admin Workspace' : 'Staff Custody Portal'}
          </Typography>
        </Box>
      </Box>

      <Divider sx={{ my: 0.5 }} />

      {/* Navigation List */}
      <List sx={{ px: 1.5, py: 1.5, flexGrow: 1 }}>
        {visibleNavItems.map((item) => {
          const targetPath = toAppPath(item.path);
          const isSelected = isDemo
            ? (targetPath === '/demo'
                ? location.pathname === '/demo' || location.pathname === '/demo/'
                : location.pathname.startsWith(targetPath))
            : location.pathname.startsWith(item.path);

          return (
            <ListItem key={item.text} disablePadding sx={{ mb: 0.6 }}>
              <ListItemButton
                onClick={() => {
                  navigate(targetPath);
                  if (isMobile) setMobileOpen(false);
                }}
                selected={isSelected}
                sx={{
                  borderRadius: 2.5,
                  py: 1.2,
                  px: 1.8,
                  '&.Mui-selected': {
                    backgroundColor: (t) =>
                      t.palette.mode === 'dark'
                        ? 'rgba(59, 130, 246, 0.2)'
                        : 'rgba(59, 130, 246, 0.12)',
                    color: 'primary.main',
                    fontWeight: 700,
                    '& .MuiListItemIcon-root': {
                      color: 'primary.main'
                    },
                    '&:hover': {
                      backgroundColor: (t) =>
                        t.palette.mode === 'dark'
                          ? 'rgba(59, 130, 246, 0.25)'
                          : 'rgba(59, 130, 246, 0.18)'
                    }
                  }
                }}
              >
                <ListItemIcon
                  sx={{
                    minWidth: 38,
                    color: isSelected ? 'primary.main' : 'text.secondary'
                  }}
                >
                  {item.icon}
                </ListItemIcon>
                <ListItemText
                  primary={item.text}
                  primaryTypographyProps={{
                    fontSize: '0.9rem',
                    fontWeight: isSelected ? 700 : 500
                  }}
                />
              </ListItemButton>
            </ListItem>
          );
        })}
      </List>

      {/* Bottom User Area */}
      <Box sx={{ p: 2, borderTop: 1, borderColor: 'divider' }}>
        <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5, mb: 1.5, px: 0.5 }}>
          <Avatar sx={{ width: 34, height: 34, bgcolor: 'primary.main', fontSize: '0.85rem', fontWeight: 700 }}>
            {user?.first_name ? user.first_name.charAt(0).toUpperCase() : (user?.username ? user.username.charAt(0).toUpperCase() : 'U')}
          </Avatar>
          <Box sx={{ minWidth: 0, flex: 1 }}>
            <Typography variant="body2" fontWeight={700} noWrap>
              {user?.first_name ? `${user.first_name} ${user.last_name || ''}`.trim() : (user?.display_name || user?.username || 'User')}
            </Typography>
            <Typography variant="caption" color="text.secondary" noWrap sx={{ display: 'block' }}>
              {user?.email || `@${user?.username}`}
            </Typography>
          </Box>
        </Box>
        <Button
          fullWidth
          variant="outlined"
          color="error"
          startIcon={<LogoutIcon />}
          onClick={logout}
          sx={{ borderRadius: 2, textTransform: 'none', py: 0.8 }}
        >
          {isDemo ? 'Exit Demo' : 'Logout'}
        </Button>
      </Box>
    </Box>
  );

  const activePageTitle = location.pathname.startsWith('/notifications')
    ? 'Notifications & Alerts'
    : (visibleNavItems.find((n) => {
        const tp = toAppPath(n.path);
        return isDemo
          ? (tp === '/demo' ? location.pathname === '/demo' || location.pathname === '/demo/' : location.pathname.startsWith(tp))
          : location.pathname.startsWith(n.path);
      })?.text || 'Dashboard');

  return (
    <Box sx={{ display: 'flex', minHeight: '100vh', bgcolor: 'background.default' }}>
      {/* App Bar */}
      <AppBar
        position="fixed"
        elevation={0}
        sx={{
          width: { md: `calc(100% - ${DRAWER_WIDTH}px)` },
          ml: { md: `${DRAWER_WIDTH}px` },
          bgcolor: 'background.paper',
          color: 'text.primary',
          borderBottom: 1,
          borderColor: 'divider',
          backdropFilter: 'blur(12px)'
        }}
      >
        <Toolbar sx={{ justifyContent: 'space-between', px: { xs: 2, md: 3 } }}>
          <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
            {isMobile && (
              <IconButton color="inherit" edge="start" onClick={handleDrawerToggle}>
                <MenuIcon />
              </IconButton>
            )}
            <Typography variant="subtitle1" sx={{ fontWeight: 700 }}>
              {activePageTitle}
            </Typography>
          </Box>

          {/* Header Action Buttons */}
          <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.2 }}>

            {!isAdmin && (
              <Tooltip title="Notifications & Automated Alerts">
                <IconButton
                  color="inherit"
                  size="small"
                  onClick={() => navigate('/notifications')}
                  sx={{
                    bgcolor: location.pathname === '/notifications' ? 'rgba(59, 130, 246, 0.15)' : 'transparent',
                    color: location.pathname === '/notifications' ? 'primary.main' : 'inherit'
                  }}
                >
                  <Badge badgeContent={staffAlertCount} color="error" max={99}>
                    {staffAlertCount > 0 ? (
                      <NotificationsActiveIcon color="warning" fontSize="small" />
                    ) : (
                      <NotificationsIcon fontSize="small" />
                    )}
                  </Badge>
                </IconButton>
              </Tooltip>
            )}

            {/* AI Copilot Trigger (Admin Only) */}
            {isAdmin && (
              <>
                <Tooltip title="AI Copilot (Ctrl+J)">
                  <Button
                    variant="outlined"
                    size="small"
                    onClick={() => setCopilotOpen(true)}
                    startIcon={<AutoAwesomeIcon sx={{ color: '#ec4899', fontSize: '18px !important' }} />}
                    sx={{
                      borderRadius: 2,
                      textTransform: 'none',
                      fontWeight: 700,
                      fontSize: '0.82rem',
                      borderColor: 'rgba(168, 85, 247, 0.4)',
                      background: 'linear-gradient(135deg, rgba(99, 102, 241, 0.1) 0%, rgba(168, 85, 247, 0.1) 100%)',
                      color: 'primary.light',
                      display: { xs: 'none', sm: 'inline-flex' },
                      '&:hover': {
                        borderColor: '#a855f7',
                        background: 'linear-gradient(135deg, rgba(99, 102, 241, 0.2) 0%, rgba(168, 85, 247, 0.2) 100%)',
                        boxShadow: '0 0 14px rgba(168, 85, 247, 0.35)'
                      }
                    }}
                  >
                    AI Copilot
                  </Button>
                </Tooltip>

                <Tooltip title="AI Copilot">
                  <IconButton
                    size="small"
                    onClick={() => setCopilotOpen(true)}
                    sx={{
                      display: { xs: 'inline-flex', sm: 'none' },
                      color: '#ec4899',
                      background: 'rgba(168, 85, 247, 0.12)'
                    }}
                  >
                    <AutoAwesomeIcon fontSize="small" />
                  </IconButton>
                </Tooltip>
              </>
            )}

            <Tooltip title={`Switch to ${colorMode.mode === 'dark' ? 'Light' : 'Dark'} mode`}>
              <IconButton onClick={colorMode.toggleColorMode} color="inherit" size="small">
                {colorMode.mode === 'dark' ? <Brightness7Icon /> : <Brightness4Icon />}
              </IconButton>
            </Tooltip>

            <IconButton
              onClick={(e) => setUserMenuAnchor(e.currentTarget)}
              size="small"
              sx={{ ml: 0.5 }}
            >
              <Avatar sx={{ width: 32, height: 32, bgcolor: 'primary.main', fontSize: '0.85rem', fontWeight: 700 }}>
                {user?.username ? user.username.charAt(0).toUpperCase() : 'U'}
              </Avatar>
            </IconButton>

            <Menu
              anchorEl={userMenuAnchor}
              open={Boolean(userMenuAnchor)}
              onClose={() => setUserMenuAnchor(null)}
              transformOrigin={{ horizontal: 'right', vertical: 'top' }}
              anchorOrigin={{ horizontal: 'right', vertical: 'bottom' }}
              PaperProps={{ sx: { minWidth: 190, borderRadius: 2, p: 0.5 } }}
            >
              <Box sx={{ px: 2, py: 1 }}>
                <Typography variant="subtitle2" fontWeight={700} noWrap>
                  {user?.first_name || user?.username || 'Staff'}
                </Typography>
                <Typography variant="caption" color="text.secondary" noWrap sx={{ display: 'block' }}>
                  {isAdmin ? 'Administrator' : 'Staff Employee'}
                </Typography>
              </Box>

              <Divider sx={{ my: 0.5 }} />

              <MenuItem onClick={() => { setUserMenuAnchor(null); setShowUpdateProfile(true); }}>
                <ListItemIcon><PersonOutlineIcon fontSize="small" color="primary" /></ListItemIcon>
                <Typography variant="body2" fontWeight={600}>Update Information</Typography>
              </MenuItem>

              <MenuItem onClick={() => { setUserMenuAnchor(null); setShowChangePassword(true); }}>
                <ListItemIcon><LockResetIcon fontSize="small" color="primary" /></ListItemIcon>
                <Typography variant="body2" fontWeight={600}>Change Password</Typography>
              </MenuItem>

              {isAdmin && (
                <>
                  <MenuItem onClick={() => { setUserMenuAnchor(null); setShowAddOwner(true); }}>
                    <ListItemIcon><PersonAddIcon fontSize="small" color="primary" /></ListItemIcon>
                    <Typography variant="body2" fontWeight={600}>Add Employee</Typography>
                  </MenuItem>

                  <MenuItem onClick={() => { setUserMenuAnchor(null); setShowManageEmployees(true); }}>
                    <ListItemIcon><PeopleIcon fontSize="small" color="primary" /></ListItemIcon>
                    <Typography variant="body2" fontWeight={600}>Manage Employees</Typography>
                  </MenuItem>
                </>
              )}

              <Divider sx={{ my: 0.5 }} />

              <MenuItem onClick={() => { setUserMenuAnchor(null); logout(); }}>
                <ListItemIcon><LogoutIcon fontSize="small" color="error" /></ListItemIcon>
                <Typography variant="body2" color="error" fontWeight={600}>Logout</Typography>
              </MenuItem>
            </Menu>
          </Box>
        </Toolbar>
      </AppBar>

      {/* Drawer */}
      <Box component="nav" sx={{ width: { md: DRAWER_WIDTH }, flexShrink: { md: 0 } }}>
        {/* Mobile Drawer */}
        <Drawer
          variant="temporary"
          open={mobileOpen}
          onClose={handleDrawerToggle}
          ModalProps={{ keepMounted: true }}
          sx={{
            display: { xs: 'block', md: 'none' },
            '& .MuiDrawer-paper': { boxSizing: 'border-box', width: DRAWER_WIDTH }
          }}
        >
          {drawerContent}
        </Drawer>

        {/* Desktop Permanent Drawer */}
        <Drawer
          variant="permanent"
          sx={{
            display: { xs: 'none', md: 'block' },
            '& .MuiDrawer-paper': {
              boxSizing: 'border-box',
              width: DRAWER_WIDTH,
              borderRight: 1,
              borderColor: 'divider'
            }
          }}
          open
        >
          {drawerContent}
        </Drawer>
      </Box>

      {/* Main Content View */}
      <Box
        component="main"
        sx={{
          flexGrow: 1,
          p: { xs: 1.25, sm: 2, md: 3, lg: 3.5 },
          width: { xs: '100%', md: `calc(100% - ${DRAWER_WIDTH}px)` },
          maxWidth: '100vw',
          overflowX: 'hidden',
          mt: { xs: '56px', sm: '64px' },
          minHeight: { xs: 'calc(100vh - 56px)', sm: 'calc(100vh - 64px)' }
        }}
      >
        {isDemo && (
          <Box
            sx={{
              mb: 2.5,
              px: 2,
              py: 1.25,
              borderRadius: 2.5,
              border: '1px solid',
              borderColor: 'primary.main',
              bgcolor: (t) => (t.palette.mode === 'dark' ? 'rgba(59, 130, 246, 0.14)' : 'rgba(59, 130, 246, 0.08)'),
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              flexWrap: 'wrap',
              gap: 1.5,
            }}
          >
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, flexWrap: 'wrap' }}>
              <Typography
                variant="caption"
                sx={{
                  px: 1,
                  py: 0.3,
                  borderRadius: 1,
                  bgcolor: 'primary.main',
                  color: '#fff',
                  fontWeight: 800,
                  letterSpacing: 0.5,
                }}
              >
                DEMO MODE
              </Typography>
              <Typography variant="body2" fontWeight={600}>
                Viewing Admin Panel with sample data — no credentials required.
              </Typography>
            </Box>
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
              <Button
                size="small"
                variant="outlined"
                onClick={() => navigate('/login?role=admin')}
                sx={{ textTransform: 'none', fontWeight: 700, borderRadius: 1.5 }}
              >
                Admin Login
              </Button>
              <Button
                size="small"
                variant="contained"
                onClick={() => navigate('/')}
                sx={{ textTransform: 'none', fontWeight: 700, borderRadius: 1.5 }}
              >
                Exit Demo
              </Button>
            </Box>
          </Box>
        )}
        <Outlet />
      </Box>

      {/* Quick Add Modals */}
      {showAddDevice && (
        <AddDeviceDialog
          open={showAddDevice}
          onClose={() => setShowAddDevice(false)}
          onDeviceCreated={() => {
            setShowAddDevice(false);
            window.location.reload();
          }}
        />
      )}

      {showAddShipment && (
        <AddShipmentDialog
          open={showAddShipment}
          onClose={() => setShowAddShipment(false)}
          onShipmentCreated={() => {
            setShowAddShipment(false);
            window.location.reload();
          }}
        />
      )}

      {showAddOwner && (
        <AddOwnerDialog
          open={showAddOwner}
          onClose={() => setShowAddOwner(false)}
          onOwnerAdded={() => {
            setShowAddOwner(false);
            window.location.reload();
          }}
        />
      )}

      {showUpdateProfile && (
        <UpdateProfileDialog
          open={showUpdateProfile}
          onClose={() => setShowUpdateProfile(false)}
        />
      )}

      {showChangePassword && (
        <ChangePasswordDialog
          open={showChangePassword}
          onClose={() => setShowChangePassword(false)}
        />
      )}

      {showManageEmployees && (
        <ManageEmployeesDialog
          open={showManageEmployees}
          onClose={() => setShowManageEmployees(false)}
        />
      )}

      {/* Admin AI Copilot Drawer (Admin Only) */}
      {isAdmin && (
        <AdminCopilotDrawer
          open={copilotOpen}
          onClose={() => setCopilotOpen(false)}
        />
      )}
    </Box>
  );
}
