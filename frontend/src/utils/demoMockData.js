/**
 * Sample / Placeholder Data & In-Memory Mock API Adapter for /demo mode.
 * Zero real business data is used or exposed here; all network requests
 * are intercepted locally when running under /demo.
 */

export const isDemoPath = () => {
  if (typeof window === 'undefined') return false;
  return window.location.pathname === '/demo' || window.location.pathname.startsWith('/demo/');
};

export const DEMO_ADMIN_USER = {
  id: 999,
  username: 'demo_admin',
  first_name: 'Alex',
  last_name: 'Morgan',
  display_name: 'Alex Morgan (Demo)',
  email: 'demo@gadgetdeluxe.store',
  role: 'ADMIN',
  is_demo: true,
};

const today = new Date();
const isoDate = (daysAgo = 0) => {
  const d = new Date(today);
  d.setDate(d.getDate() - daysAgo);
  return d.toISOString().split('T')[0];
};
const isoDateTime = (daysAgo = 0) => {
  const d = new Date(today);
  d.setDate(d.getDate() - daysAgo);
  return d.toISOString();
};

const DEMO_USERS = [
  DEMO_ADMIN_USER,
  { id: 101, username: 'rahim_sales', first_name: 'Rahim', last_name: 'Uddin', display_name: 'Rahim Uddin', email: 'rahim@example.com', role: 'EMPLOYEE', is_active: true },
  { id: 102, username: 'sadia_tech', first_name: 'Sadia', last_name: 'Rahman', display_name: 'Sadia Rahman', email: 'sadia@example.com', role: 'EMPLOYEE', is_active: true },
  { id: 103, username: 'tanvir_ops', first_name: 'Tanvir', last_name: 'Hasan', display_name: 'Tanvir Hasan', email: 'tanvir@example.com', role: 'EMPLOYEE', is_active: true },
];

let demoDevices = [
  {
    id: 1001,
    model: 'iPhone 16 Pro Max',
    capacity: '256GB',
    color: 'Desert Titanium',
    variant: 'USA (LL/A)',
    imei: '350110000001001',
    serial_number: 'G6TDEMO1001',
    battery_health: 100,
    battery_cycle: 4,
    current_status: 'IN_STOCK',
    purchase_price: 138000,
    shipping_cost: 4500,
    repair_cost: 0,
    total_cost: 142500,
    selling_price: 158000,
    is_b2b: false,
    current_owner: DEMO_ADMIN_USER,
    owner_name: 'Alex Morgan (Demo)',
    received_date_bd: isoDate(1),
    created_at: isoDateTime(1),
    notes: 'Sample flagship unit — Box & original cable included.',
    photos: [],
    assignments: [],
  },
  {
    id: 1002,
    model: 'iPhone 15 Pro',
    capacity: '128GB',
    color: 'Natural Titanium',
    variant: 'ZP/A (HK)',
    imei: '350110000001002',
    serial_number: 'G6TDEMO1002',
    battery_health: 96,
    battery_cycle: 84,
    current_status: 'IN_STOCK',
    purchase_price: 104000,
    shipping_cost: 4000,
    repair_cost: 0,
    total_cost: 108000,
    selling_price: 119500,
    is_b2b: false,
    current_owner: DEMO_ADMIN_USER,
    owner_name: 'Alex Morgan (Demo)',
    received_date_bd: isoDate(2),
    created_at: isoDateTime(2),
    notes: 'Clean condition, Face ID & True Tone verified.',
    photos: [],
    assignments: [],
  },
  {
    id: 1003,
    model: 'Samsung Galaxy S24 Ultra',
    capacity: '512GB',
    color: 'Titanium Gray',
    variant: 'Global',
    imei: '350110000001003',
    serial_number: 'R5CDEMO1003',
    battery_health: 99,
    battery_cycle: 18,
    current_status: 'IN_STOCK',
    purchase_price: 112000,
    shipping_cost: 4200,
    repair_cost: 0,
    total_cost: 116200,
    selling_price: 129000,
    is_b2b: false,
    current_owner: DEMO_USERS[1],
    owner_name: 'Rahim Uddin',
    received_date_bd: isoDate(3),
    created_at: isoDateTime(3),
    notes: 'Assigned to showroom custody.',
    photos: [],
    assignments: [],
  },
  {
    id: 1004,
    model: 'iPhone 14 Pro Max',
    capacity: '256GB',
    color: 'Deep Purple',
    variant: 'USA (LL/A)',
    imei: '350110000001004',
    serial_number: 'G6TDEMO1004',
    battery_health: 89,
    battery_cycle: 312,
    current_status: 'UNDER_REPAIR',
    purchase_price: 76000,
    shipping_cost: 3500,
    repair_cost: 4500,
    total_cost: 84000,
    selling_price: 94000,
    is_b2b: false,
    current_owner: DEMO_USERS[2],
    owner_name: 'Sadia Rahman',
    received_date_bd: isoDate(5),
    created_at: isoDateTime(5),
    notes: 'Ear speaker mesh replacement in progress.',
    photos: [],
    assignments: [],
  },
  {
    id: 1005,
    model: 'iPhone 16',
    capacity: '128GB',
    color: 'Ultramarine',
    variant: 'Japan (J/A)',
    imei: '350110000001005',
    serial_number: 'G6TDEMO1005',
    battery_health: 100,
    battery_cycle: 2,
    current_status: 'WAITING_SHIPMENT',
    purchase_price: 89000,
    shipping_cost: 3800,
    repair_cost: 0,
    total_cost: 92800,
    selling_price: 103000,
    is_b2b: false,
    current_owner: DEMO_ADMIN_USER,
    owner_name: 'Alex Morgan (Demo)',
    received_date_bd: isoDate(0),
    created_at: isoDateTime(0),
    notes: 'In transit — Batch #DEMO-DXB-09.',
    photos: [],
    assignments: [],
  },
  {
    id: 1006,
    model: 'Google Pixel 9 Pro',
    capacity: '256GB',
    color: 'Obsidian',
    variant: 'USA (LL/A)',
    imei: '350110000001006',
    serial_number: 'PX9DEMO1006',
    battery_health: 100,
    battery_cycle: 7,
    current_status: 'IN_STOCK',
    purchase_price: 86000,
    shipping_cost: 3500,
    repair_cost: 0,
    total_cost: 89500,
    selling_price: 99500,
    is_b2b: false,
    current_owner: DEMO_ADMIN_USER,
    owner_name: 'Alex Morgan (Demo)',
    received_date_bd: isoDate(4),
    created_at: isoDateTime(4),
    notes: 'Unlocked, mint sample unit.',
    photos: [],
    assignments: [],
  },
  {
    id: 1007,
    model: 'iPhone 15 Pro Max',
    capacity: '256GB',
    color: 'Blue Titanium',
    variant: 'USA (LL/A)',
    imei: '350110000001007',
    serial_number: 'G6TDEMO1007',
    battery_health: 95,
    battery_cycle: 110,
    current_status: 'SOLD',
    purchase_price: 118000,
    shipping_cost: 4000,
    repair_cost: 0,
    total_cost: 122000,
    selling_price: 136500,
    is_b2b: false,
    current_owner: DEMO_USERS[1],
    owner_name: 'Rahim Uddin',
    received_date_bd: isoDate(9),
    created_at: isoDateTime(9),
    photos: [],
    assignments: [],
  },
  {
    id: 1008,
    model: 'iPhone 13',
    capacity: '128GB',
    color: 'Midnight',
    variant: 'Global',
    imei: '350110000001008',
    serial_number: 'G6TDEMO1008',
    battery_health: 91,
    battery_cycle: 245,
    current_status: 'SOLD',
    purchase_price: 52000,
    shipping_cost: 3000,
    repair_cost: 0,
    total_cost: 55000,
    selling_price: 63500,
    is_b2b: false,
    current_owner: DEMO_USERS[3],
    owner_name: 'Tanvir Hasan',
    received_date_bd: isoDate(12),
    created_at: isoDateTime(12),
    photos: [],
    assignments: [],
  },
  {
    id: 1009,
    model: 'iPhone 15',
    capacity: '128GB',
    color: 'Pink',
    variant: 'SG/A',
    imei: '350110000001009',
    serial_number: 'G6TDEMO1009',
    battery_health: 98,
    battery_cycle: 34,
    current_status: 'IN_STOCK',
    purchase_price: 75000,
    shipping_cost: 3200,
    repair_cost: 0,
    total_cost: 78200,
    selling_price: 88000,
    is_b2b: true,
    b2b_partner: 'Apex Gadgets BD',
    current_owner: DEMO_ADMIN_USER,
    owner_name: 'Alex Morgan (Demo)',
    received_date_bd: isoDate(3),
    created_at: isoDateTime(3),
    notes: 'B2B consignment sample.',
    photos: [],
    assignments: [],
  },
  {
    id: 1010,
    model: 'iPhone 16 Pro',
    capacity: '256GB',
    color: 'Black Titanium',
    variant: 'USA (LL/A)',
    imei: '350110000001010',
    serial_number: 'G6TDEMO1010',
    battery_health: 100,
    battery_cycle: 1,
    current_status: 'SOLD',
    purchase_price: 128000,
    shipping_cost: 4200,
    repair_cost: 0,
    total_cost: 132200,
    selling_price: 147000,
    is_b2b: false,
    current_owner: DEMO_ADMIN_USER,
    owner_name: 'Alex Morgan (Demo)',
    received_date_bd: isoDate(6),
    created_at: isoDateTime(6),
    photos: [],
    assignments: [],
  },
];

let demoSales = [
  {
    id: 501,
    device: 1010,
    device_model: 'iPhone 16 Pro',
    device_variant: 'USA (LL/A)',
    device_capacity: '256GB',
    device_color: 'Black Titanium',
    device_imei: '350110000001010',
    selling_price: 147000,
    final_price: 147000,
    purchase_price: 128000,
    total_cost: 132200,
    profit: 14800,
    sold_by: 'Alex Morgan',
    seller_name: 'Alex Morgan',
    customer_name: 'Tariqul Islam',
    customer_phone: '01700-000101',
    sale_date: isoDate(0),
    created_at: isoDateTime(0),
    invoice_number: 'INV-DEMO-501',
  },
  {
    id: 502,
    device: 1007,
    device_model: 'iPhone 15 Pro Max',
    device_variant: 'USA (LL/A)',
    device_capacity: '256GB',
    device_color: 'Blue Titanium',
    device_imei: '350110000001007',
    selling_price: 136500,
    final_price: 136500,
    purchase_price: 118000,
    total_cost: 122000,
    profit: 14500,
    sold_by: 'Rahim Uddin',
    seller_name: 'Rahim Uddin',
    customer_name: 'Nusrat Jahan',
    customer_phone: '01800-000202',
    sale_date: isoDate(2),
    created_at: isoDateTime(2),
    invoice_number: 'INV-DEMO-502',
  },
  {
    id: 503,
    device: 1008,
    device_model: 'iPhone 13',
    device_variant: 'Global',
    device_capacity: '128GB',
    device_color: 'Midnight',
    device_imei: '350110000001008',
    selling_price: 63500,
    final_price: 63500,
    purchase_price: 52000,
    total_cost: 55000,
    profit: 8500,
    sold_by: 'Tanvir Hasan',
    seller_name: 'Tanvir Hasan',
    customer_name: 'Farhan Ahmed',
    customer_phone: '01900-000303',
    sale_date: isoDate(4),
    created_at: isoDateTime(4),
    invoice_number: 'INV-DEMO-503',
  },
  {
    id: 504,
    device: 1002,
    device_model: 'iPhone 14 Pro',
    device_variant: 'ZP/A (HK)',
    device_capacity: '256GB',
    device_color: 'Space Black',
    device_imei: '350110000000994',
    selling_price: 96000,
    final_price: 96000,
    purchase_price: 83000,
    total_cost: 86500,
    profit: 9500,
    sold_by: 'Rahim Uddin',
    seller_name: 'Rahim Uddin',
    customer_name: 'Mehedi Hasan',
    customer_phone: '01600-000404',
    sale_date: isoDate(6),
    created_at: isoDateTime(6),
    invoice_number: 'INV-DEMO-504',
  },
  {
    id: 505,
    device: 1001,
    device_model: 'Samsung Galaxy S23 Ultra',
    device_variant: 'Global',
    device_capacity: '256GB',
    device_color: 'Phantom Black',
    device_imei: '350110000000995',
    selling_price: 84000,
    final_price: 84000,
    purchase_price: 72000,
    total_cost: 75000,
    profit: 9000,
    sold_by: 'Sadia Rahman',
    seller_name: 'Sadia Rahman',
    customer_name: 'Kamrul Hasan',
    customer_phone: '01500-000505',
    sale_date: isoDate(8),
    created_at: isoDateTime(8),
    invoice_number: 'INV-DEMO-505',
  },
];

let demoShipments = [
  {
    id: 201,
    batch_name: 'DXB-AIR-2027-01',
    origin: 'Dubai, UAE',
    carrier: 'DHL Express',
    tracking_number: 'DEMO-DHL-884120',
    status: 'IN_TRANSIT',
    total_devices: 8,
    total_shipping_cost: 30400,
    shipped_date: isoDate(2),
    expected_arrival: isoDate(-2),
    notes: 'Sample air cargo shipment',
  },
  {
    id: 202,
    batch_name: 'USA-NYC-2026-12',
    origin: 'New York, USA',
    carrier: 'FedEx Priority',
    tracking_number: 'DEMO-FDX-551904',
    status: 'RECEIVED',
    total_devices: 14,
    total_shipping_cost: 56000,
    shipped_date: isoDate(15),
    received_date: isoDate(9),
    notes: 'Cleared customs and verified.',
  },
];

let demoRepairs = [
  {
    id: 301,
    device: 1004,
    device_model: 'iPhone 14 Pro Max',
    device_imei: '350110000001004',
    issue_description: 'Ear speaker mesh replacement & ultrasonic clean',
    technician_name: 'Sadia Rahman',
    repair_cost: 4500,
    status: 'IN_PROGRESS',
    sent_date: isoDate(2),
    created_at: isoDateTime(2),
  },
  {
    id: 302,
    device: 1008,
    device_model: 'iPhone 13',
    device_imei: '350110000001008',
    issue_description: 'True Tone calibration & battery seal',
    technician_name: 'Sadia Rahman',
    repair_cost: 1800,
    status: 'COMPLETED',
    sent_date: isoDate(14),
    completed_date: isoDate(13),
    created_at: isoDateTime(14),
  },
];

let demoOtherGoods = [
  {
    id: 401,
    order_code: 'GD-ORD-9012',
    product_name: 'Apple AirPods Pro (2nd Gen, USB-C)',
    customer_name: 'Arif Chowdhury',
    customer_phone: '01700-000888',
    status: 'IN_TRANSIT',
    selling_price: 28500,
    cost_price: 24000,
    advance_paid: 5000,
    created_at: isoDateTime(1),
  },
  {
    id: 402,
    order_code: 'GD-ORD-9013',
    product_name: 'MacBook Air M3 13" (16GB/512GB)',
    customer_name: 'Zarin Tasnim',
    customer_phone: '01800-000999',
    status: 'DELIVERED',
    selling_price: 154000,
    cost_price: 141000,
    advance_paid: 154000,
    created_at: isoDateTime(7),
  },
];

function buildDashboardStats() {
  const inStock = demoDevices.filter((d) => d.current_status === 'IN_STOCK').length;
  const sold = demoDevices.filter((d) => d.current_status === 'SOLD').length;
  const waitingShipment = demoDevices.filter((d) => d.current_status === 'WAITING_SHIPMENT').length;
  const underRepair = demoDevices.filter((d) => d.current_status === 'UNDER_REPAIR').length;
  const totalAssets = demoDevices
    .filter((d) => d.current_status !== 'SOLD')
    .reduce((acc, d) => acc + (Number(d.total_cost) || 0), 0);
  const todayStr = isoDate(0);
  const todaySales = demoSales
    .filter((s) => s.sale_date === todayStr)
    .reduce((acc, s) => acc + (Number(s.selling_price) || 0), 0);

  return {
    total_devices: demoDevices.length,
    total_assets: totalAssets,
    in_stock: inStock,
    sold,
    waiting_shipment: waitingShipment,
    under_repair: underRepair,
    today_sales: todaySales,
    others_owned: demoDevices.filter((d) => d.current_status !== 'SOLD' && d.current_owner?.id !== DEMO_ADMIN_USER.id).length,
    pending_sale_requests_count: 1,
    pending_applications_count: 0,
    last_sold_date: demoSales[0]?.sale_date || isoDate(0),
  };
}

function buildAnalyticsStats() {
  return {
    summary: {
      total_revenue: 527000,
      total_investment: 470700,
      total_profit: 56300,
      net_profit: 51800,
      profit_margin: 10.7,
      roi_percentage: 12.0,
      total_sales_count: 5,
      total_devices_invested: 10,
      avg_investment_per_device: 94140,
      total_repair_cost: 6300,
      repair_devices_count: 2,
      repairs_completed: 1,
      total_shipping_cost: 86400,
      shipment_batches_count: 2,
      shipment_devices_count: 22,
    },
    best_seller: {
      seller_id: 101,
      username: 'rahim_sales',
      display_name: 'Rahim Uddin',
      units_sold: 2,
      total_revenue: 232500,
      total_profit: 24000,
      avg_turnaround_days: 4,
    },
    sellers_ranking: [
      {
        seller_id: 101,
        profit_rank: 1,
        username: 'rahim_sales',
        display_name: 'Rahim Uddin',
        units_sold: 2,
        total_revenue: 232500,
        total_profit: 24000,
        avg_turnaround_days: 4,
      },
      {
        seller_id: 999,
        profit_rank: 2,
        username: 'demo_admin',
        display_name: 'Alex Morgan',
        units_sold: 1,
        total_revenue: 147000,
        total_profit: 14800,
        avg_turnaround_days: 6,
      },
      {
        seller_id: 102,
        profit_rank: 3,
        username: 'sadia_tech',
        display_name: 'Sadia Rahman',
        units_sold: 1,
        total_revenue: 84000,
        total_profit: 9000,
        avg_turnaround_days: 5,
      },
      {
        seller_id: 103,
        profit_rank: 4,
        username: 'tanvir_ops',
        display_name: 'Tanvir Hasan',
        units_sold: 1,
        total_revenue: 63500,
        total_profit: 8500,
        avg_turnaround_days: 8,
      },
    ],
    top_models: [
      { model: 'iPhone 16 Pro', units_sold: 1, total_revenue: 147000, total_profit: 14800 },
      { model: 'iPhone 15 Pro Max', units_sold: 1, total_revenue: 136500, total_profit: 14500 },
      { model: 'iPhone 14 Pro', units_sold: 1, total_revenue: 96000, total_profit: 9500 },
      { model: 'Samsung Galaxy S23 Ultra', units_sold: 1, total_revenue: 84000, total_profit: 9000 },
      { model: 'iPhone 13', units_sold: 1, total_revenue: 63500, total_profit: 8500 },
    ],
  };
}

function makeResponse(config, data, status = 200) {
  return {
    data,
    status,
    statusText: 'OK',
    headers: {},
    config,
    request: {},
  };
}

export async function handleDemoApiRequest(config) {
  const method = (config.method || 'get').toLowerCase();
  const rawUrl = config.url || '';
  const path = rawUrl.split('?')[0];
  const params = config.params || {};

  // Small realistic delay so UI spinners feel natural without lagging
  await new Promise((r) => setTimeout(r, 120));

  if (path === '/api/users/me/') {
    return makeResponse(config, DEMO_ADMIN_USER);
  }
  if (path === '/api/users/') {
    return makeResponse(config, DEMO_USERS);
  }
  if (path === '/api/dashboard/stats/') {
    return makeResponse(config, buildDashboardStats());
  }
  if (path === '/api/analytics/') {
    return makeResponse(config, buildAnalyticsStats());
  }
  if (path === '/api/devices/scan/') {
    const code = (params.code || '').toLowerCase();
    const match = demoDevices.find(
      (d) =>
        d.imei?.toLowerCase().includes(code) ||
        d.serial_number?.toLowerCase().includes(code) ||
        d.model?.toLowerCase().includes(code)
    );
    return makeResponse(config, match ? { found: true, device: match } : { found: false });
  }
  if (path === '/api/devices/' && method === 'get') {
    let list = [...demoDevices];
    if (params.is_b2b === true || params.is_b2b === 'true') {
      list = list.filter((d) => d.is_b2b);
    } else if (params.is_b2b === false || params.is_b2b === 'false') {
      list = list.filter((d) => !d.is_b2b);
    }
    if (params.search) {
      const q = String(params.search).toLowerCase();
      list = list.filter(
        (d) =>
          d.model?.toLowerCase().includes(q) ||
          d.imei?.toLowerCase().includes(q) ||
          d.serial_number?.toLowerCase().includes(q)
      );
    }
    return makeResponse(config, list);
  }
  if (path === '/api/devices/' && method === 'post') {
    const body = typeof config.data === 'string' ? JSON.parse(config.data) : config.data || {};
    const created = {
      id: Date.now(),
      ...body,
      current_status: body.current_status || 'IN_STOCK',
      current_owner: DEMO_ADMIN_USER,
      owner_name: DEMO_ADMIN_USER.display_name,
      created_at: new Date().toISOString(),
      received_date_bd: isoDate(0),
      photos: [],
      assignments: [],
    };
    demoDevices = [created, ...demoDevices];
    return makeResponse(config, created, 201);
  }
  if (path.startsWith('/api/devices/') && method === 'patch') {
    const id = Number(path.split('/')[3]);
    const body = typeof config.data === 'string' ? JSON.parse(config.data) : config.data || {};
    demoDevices = demoDevices.map((d) => (d.id === id ? { ...d, ...body } : d));
    const updated = demoDevices.find((d) => d.id === id) || { id, ...body };
    return makeResponse(config, updated);
  }
  if (path.startsWith('/api/devices/') && method === 'delete') {
    const id = Number(path.split('/')[3]);
    demoDevices = demoDevices.filter((d) => d.id !== id);
    return makeResponse(config, { deleted: true }, 204);
  }
  if (path === '/api/sales/' && method === 'get') {
    return makeResponse(config, demoSales);
  }
  if (path === '/api/sales/' && method === 'post') {
    const body = typeof config.data === 'string' ? JSON.parse(config.data) : config.data || {};
    const created = {
      id: Date.now(),
      ...body,
      sale_date: body.sale_date || isoDate(0),
      created_at: new Date().toISOString(),
      sold_by: DEMO_ADMIN_USER.display_name,
      invoice_number: `INV-DEMO-${Math.floor(600 + Math.random() * 399)}`,
    };
    demoSales = [created, ...demoSales];
    return makeResponse(config, created, 201);
  }
  if (path === '/api/shipments/' && method === 'get') {
    return makeResponse(config, demoShipments);
  }
  if (path === '/api/repairs/' && method === 'get') {
    return makeResponse(config, demoRepairs);
  }
  if (path === '/api/other-goods/' && method === 'get') {
    return makeResponse(config, demoOtherGoods);
  }
  if (path === '/api/device-sale-requests/') {
    return makeResponse(config, [
      {
        id: 701,
        device_model: 'Samsung Galaxy S24 Ultra',
        device_imei: '350110000001003',
        requested_by_name: 'Rahim Uddin',
        proposed_price: 128500,
        status: 'PENDING',
        created_at: isoDateTime(0),
      },
    ]);
  }
  if (path === '/api/employee-applications/' || path === '/api/profile-update-requests/' || path === '/api/customers/') {
    return makeResponse(config, []);
  }
  if (path === '/api/sync/status/') {
    return makeResponse(config, { status: 'DEMO_MODE', last_synced: new Date().toISOString() });
  }

  // Fallback for any other endpoint in demo mode
  return makeResponse(config, method === 'get' ? [] : { ok: true, demo: true });
}
