package com.imei.inventory.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imei.inventory.data.model.DeviceDto
import com.imei.inventory.data.model.UserDto
import com.imei.inventory.ui.theme.*
import com.imei.inventory.ui.components.CopyableText
import com.imei.inventory.ui.components.DeviceCameraBadge
import com.imei.inventory.ui.components.ExpressiveSearchBar
import com.imei.inventory.ui.components.StatusBadge
import com.imei.inventory.ui.components.VariantBadge
import com.imei.inventory.viewmodel.MainInventoryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryTab(
    token: String,
    viewModel: MainInventoryViewModel,
    initialTab: Int = 0,
    onSelectDevice: (DeviceDto) -> Unit,
    onOpenAddDevice: () -> Unit,
    onOpenMarkSold: (DeviceDto) -> Unit = {}
) {
    // 0 = Active Inventory, 1 = B2B Wholesale, 2 = Archive / Sold (driven by nav bar / drawer)
    val selectedTab = initialTab
    var isGroupedView by remember { mutableStateOf(true) }
    val expandedGroups = remember { mutableStateMapOf<String, Boolean>() }
    var deviceForCustody by remember { mutableStateOf<DeviceDto?>(null) }

    var showSearchBar by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }
    var searchQuery by remember { mutableStateOf("") }
    var selectedVariantFilter by remember { mutableStateOf<String?>(null) }
    var selectedOwnerFilter by remember { mutableStateOf<String?>(null) }
    val selectedStatusFilter by viewModel.selectedStatusFilter.collectAsState()

    LaunchedEffect(showSearchBar) {
        if (showSearchBar) {
            kotlinx.coroutines.delay(120)
            try {
                searchFocusRequester.requestFocus()
            } catch (_: Exception) { }
        }
    }

    val devices by viewModel.devices.collectAsState()
    val users by viewModel.users.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    val activeStatusOptions = listOf(
        null to "All Status",
        "IN_STOCK" to "In Stock",
        "WAITING_SHIPMENT" to "Waiting Shipment",
        "UNDER_REPAIR" to "Under Repair"
    )

    val variantOptions = listOf(
        null to "All Variants",
        "WIFI" to "WIFI",
        "USA" to "USA",
        "Global" to "Global",
        "Modified" to "Modified",
        "Chinese" to "Chinese"
    )

    // Distinct owners extracted dynamically
    val ownerOptions = remember(devices) {
        devices.mapNotNull { it.currentOwnerName?.trim() }
            .filter {
                it.isNotBlank() &&
                !it.equals("admin", ignoreCase = true) &&
                !it.equals("ochi", ignoreCase = true)
            }
            .distinct()
            .sorted()
    }

    val statusPriority = mapOf(
        "IN_STOCK" to 1,
        "UNDER_REPAIR" to 2,
        "WAITING_SHIPMENT" to 3,
        "SOLD" to 4
    )

    // Filter and sort devices based on selected tab and filters
    val filteredDevices = remember(
        devices,
        selectedTab,
        selectedVariantFilter,
        selectedOwnerFilter,
        selectedStatusFilter,
        searchQuery
    ) {
        val tabFiltered = when (selectedTab) {
            0 -> devices.filter { !it.currentStatus.equals("SOLD", ignoreCase = true) && !it.isB2B }
            1 -> devices.filter { it.isB2B }
            else -> devices.filter { it.currentStatus.equals("SOLD", ignoreCase = true) }
        }

        val filtered = tabFiltered.filter { dev ->
            val matchesStatus = selectedStatusFilter == null || dev.currentStatus.equals(selectedStatusFilter, ignoreCase = true)
            val matchesVariant = selectedVariantFilter == null || dev.variant?.equals(selectedVariantFilter, ignoreCase = true) == true
            val matchesOwner = selectedOwnerFilter == null || dev.currentOwnerName?.equals(selectedOwnerFilter, ignoreCase = true) == true
            val matchesQuery = searchQuery.isBlank() ||
                    dev.model.contains(searchQuery, ignoreCase = true) ||
                    dev.imei.contains(searchQuery, ignoreCase = true) ||
                    (dev.serialNumber?.contains(searchQuery, ignoreCase = true) == true) ||
                    (dev.capacity?.contains(searchQuery, ignoreCase = true) == true) ||
                    (dev.color?.contains(searchQuery, ignoreCase = true) == true) ||
                    (dev.currentOwnerName?.contains(searchQuery, ignoreCase = true) == true) ||
                    (dev.b2bShopName?.contains(searchQuery, ignoreCase = true) == true)
            matchesStatus && matchesVariant && matchesOwner && matchesQuery
        }

        // Sort: IN_STOCK first in active tab
        filtered.sortedWith(
            compareBy<DeviceDto> { statusPriority[it.currentStatus] ?: 99 }
                .thenByDescending { it.id }
        )
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (showSearchBar) {
                        searchQuery = ""
                        showSearchBar = false
                    } else {
                        showSearchBar = true
                    }
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.size(56.dp)
            ) {
                Icon(
                    imageVector = if (showSearchBar) Icons.Default.Close else Icons.Default.Search,
                    contentDescription = if (showSearchBar) "Close Search" else "Search Devices",
                    modifier = Modifier.size(24.dp)
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            // Collapsible Search Input (toggled by Search FAB)
            AnimatedVisibility(
                visible = showSearchBar || searchQuery.isNotBlank(),
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column {
                    ExpressiveSearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = when (selectedTab) {
                            0 -> "Search Active IMEI, Model, Owner..."
                            1 -> "Search B2B IMEI, Model, Shop..."
                            else -> "Search Sold Archive IMEI, Model..."
                        },
                        modifier = Modifier.focusRequester(searchFocusRequester)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            // Status Filter Row (only on Active Tab)
            if (selectedTab == 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    activeStatusOptions.forEach { (statusKey, label) ->
                        val isSelected = selectedStatusFilter == statusKey
                        FilterChip(
                            selected = isSelected,
                            onClick = { viewModel.setStatusFilter(statusKey) },
                            label = {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            shape = RoundedCornerShape(percent = 50),
                            modifier = Modifier.height(32.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = Color.White,
                                containerColor = MaterialTheme.colorScheme.surface,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                borderColor = if (isSelected) Color.Transparent else MaterialTheme.colorScheme.outlineVariant,
                                enabled = true,
                                selected = isSelected
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }

            // Variant & Owner Filter Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Owner Filters
                ownerOptions.forEach { ownerName ->
                    val isSelected = selectedOwnerFilter == ownerName
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            if (isSelected) {
                                selectedOwnerFilter = null
                                viewModel.setStatusFilter(null)
                            } else {
                                selectedOwnerFilter = ownerName
                                viewModel.setStatusFilter("IN_STOCK")
                            }
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        label = {
                            Text(
                                text = ownerName,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        shape = RoundedCornerShape(percent = 50),
                        modifier = Modifier.height(32.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = Color.White,
                            containerColor = MaterialTheme.colorScheme.surface,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            borderColor = if (isSelected) Color.Transparent else MaterialTheme.colorScheme.outlineVariant,
                            enabled = true,
                            selected = isSelected
                        )
                    )
                }

                // Variant Filters
                variantOptions.drop(1).forEach { (vKey, label) ->
                    val isSelected = selectedVariantFilter == vKey
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedVariantFilter = if (isSelected) null else vKey },
                        label = {
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        shape = RoundedCornerShape(percent = 50),
                        modifier = Modifier.height(32.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = Color.White,
                            containerColor = MaterialTheme.colorScheme.surface,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            borderColor = if (isSelected) Color.Transparent else MaterialTheme.colorScheme.outlineVariant,
                            enabled = true,
                            selected = isSelected
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Results count + View Mode Toggle + Clear Filters
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${filteredDevices.size} ${if (selectedTab == 0) "Active" else if (selectedTab == 1) "B2B" else "Archived"} Devices",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectedStatusFilter != null || selectedVariantFilter != null || selectedOwnerFilter != null || searchQuery.isNotBlank()) {
                        Text(
                            text = "Clear Filters",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                searchQuery = ""
                                selectedVariantFilter = null
                                selectedOwnerFilter = null
                                viewModel.setStatusFilter(null)
                            }
                        )
                    }
                    if (selectedTab == 0) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(percent = 50))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .clickable { isGroupedView = !isGroupedView }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isGroupedView) Icons.Default.Layers else Icons.Default.ViewAgenda,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (isGroupedView) "Grouped" else "Flat List",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            val groupedDevices = remember(filteredDevices) {
                filteredDevices.groupBy { dev ->
                    DeviceGroupKey(
                        model = dev.model.trim(),
                        capacity = dev.capacity?.trim().orEmpty(),
                        variant = dev.variant?.trim().orEmpty()
                    )
                }.entries.map { (key, list) ->
                    DeviceModelGroup(
                        keyString = "${key.model}|${key.capacity}|${key.variant}",
                        model = key.model,
                        capacity = key.capacity.ifBlank { null },
                        variant = key.variant.ifBlank { null },
                        devices = list
                    )
                }
            }

            // Devices List (Model-Grouped or Flat with Swipe Actions)
            if (isLoading && filteredDevices.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (filteredDevices.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = when (selectedTab) {
                            0 -> "No active devices match filters"
                            1 -> "No B2B wholesale devices found"
                            else -> "No archived sold devices found"
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                }
            } else if (selectedTab == 0 && isGroupedView) {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 84.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(groupedDevices, key = { it.keyString }) { group ->
                        val isExpanded = searchQuery.isNotBlank() || (expandedGroups[group.keyString] == true)
                        ModelGroupCard(
                            group = group,
                            isExpanded = isExpanded,
                            autoExpandColors = searchQuery.isNotBlank(),
                            showStatusBadges = selectedStatusFilter == null,
                            onToggleExpand = {
                                expandedGroups[group.keyString] = !isExpanded
                            },
                            onSelectDevice = onSelectDevice,
                            onSwipeAssign = { dev -> deviceForCustody = dev },
                            onSwipeMarkSold = { dev -> onOpenMarkSold(dev) },
                            onStatusChange = { dev, newStatus ->
                                viewModel.updateDevice(token, dev.id, mapOf("current_status" to newStatus)) {}
                            }
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 84.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredDevices, key = { it.id }) { device ->
                        val cardContent = @Composable {
                            CompactDeviceCard(
                                device = device,
                                isArchiveView = selectedTab == 2,
                                onClick = { onSelectDevice(device) },
                                onStatusChange = { newStatus ->
                                    viewModel.updateDevice(token, device.id, mapOf("current_status" to newStatus)) {}
                                },
                                onRestoreToStock = {
                                    viewModel.updateDevice(token, device.id, mapOf("current_status" to "IN_STOCK")) {}
                                }
                            )
                        }
                        if (selectedTab == 0) {
                            SwipeableDeviceRow(
                                onSwipeAssign = { deviceForCustody = device },
                                onSwipeMarkSold = { onOpenMarkSold(device) }
                            ) {
                                cardContent()
                            }
                        } else {
                            cardContent()
                        }
                    }
                }
            }
        }
    }

    // Quick Assign Custody Bottom Sheet (triggered by Swipe Right)
    deviceForCustody?.let { targetDevice ->
        AssignCustodyBottomSheet(
            device = targetDevice,
            users = users,
            onDismiss = { deviceForCustody = null },
            onSelectOwner = { userId ->
                viewModel.updateDevice(
                    token = token,
                    deviceId = targetDevice.id,
                    updates = mapOf("current_owner" to userId)
                ) {
                    deviceForCustody = null
                }
            }
        )
    }
}

@Composable
fun CompactDeviceCard(
    device: DeviceDto,
    isArchiveView: Boolean = false,
    onClick: () -> Unit,
    onStatusChange: (String) -> Unit,
    onRestoreToStock: () -> Unit = {}
) {
    var expandedMenu by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            // Row 1: Model Name + Variant Badge + Status Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = device.model,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    val photoCount = device.allPhotos.size
                    if (photoCount > 0) {
                        DeviceCameraBadge(count = photoCount)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    VariantBadge(device.variant)
                    StatusBadge(device.currentStatus, device.statusDisplay)
                }
            }

            if (!device.color.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Color:",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = device.color,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Row 2: Monospace Copyable IMEI + Storage + Battery
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CopyableText(label = "IMEI", value = device.imei)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    device.capacity?.let {
                        Text(it, color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    if (device.batteryHealth != null || device.batteryCycle != null) {
                        val batteryText = buildString {
                            append("🔋 ")
                            if (device.batteryHealth != null) append("${device.batteryHealth}%")
                            if (device.batteryCycle != null) {
                                if (device.batteryHealth != null) append(" • ")
                                append("${device.batteryCycle}c")
                            }
                        }
                        Text(batteryText, color = AccentEmerald, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Row 3: Owner / Pricing + Quick Status or Restore Action
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isArchiveView) {
                    val priceDisplay = if (device.sellingPrice != null) {
                        "💰 Sold: ৳${Math.round(device.sellingPrice).toInt()}"
                    } else {
                        "💰 Sold Device"
                    }
                    Text(
                        text = priceDisplay,
                        color = AccentEmerald,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )

                    // Quick Un-Archive Button
                    Button(
                        onClick = onRestoreToStock,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        shape = RoundedCornerShape(percent = 50),
                        modifier = Modifier.height(26.dp)
                    ) {
                        Text(
                            text = "↺ Restore to Stock",
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    if (device.isB2B) {
                        val shopName = if (!device.b2bShopName.isNullOrBlank()) device.b2bShopName else "B2B Shop Client"
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "🏪 $shopName",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        val ownerName = if (!device.currentOwnerName.isNullOrBlank()) device.currentOwnerName else "Unassigned"
                        val isUnassigned = device.currentOwnerName.isNullOrBlank()

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = ownerName,
                                color = if (isUnassigned) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Box {
                        Button(
                            onClick = { expandedMenu = true },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(percent = 50),
                            modifier = Modifier.height(26.dp)
                        ) {
                            Text(
                                text = "Status ▾",
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        DropdownMenu(
                            expanded = expandedMenu,
                            onDismissRequest = { expandedMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("In Stock", fontSize = 13.sp) },
                                onClick = {
                                    expandedMenu = false
                                    onStatusChange("IN_STOCK")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Under Repair", fontSize = 13.sp) },
                                onClick = {
                                    expandedMenu = false
                                    onStatusChange("UNDER_REPAIR")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Sold (Archive)", fontSize = 13.sp) },
                                onClick = {
                                    expandedMenu = false
                                    onStatusChange("SOLD")
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class DeviceGroupKey(
    val model: String,
    val capacity: String,
    val variant: String
)

private data class DeviceModelGroup(
    val keyString: String,
    val model: String,
    val capacity: String?,
    val variant: String?,
    val devices: List<DeviceDto>
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelGroupCard(
    group: DeviceModelGroup,
    isExpanded: Boolean,
    autoExpandColors: Boolean = false,
    showStatusBadges: Boolean = true,
    onToggleExpand: () -> Unit,
    onSelectDevice: (DeviceDto) -> Unit,
    onSwipeAssign: (DeviceDto) -> Unit,
    onSwipeMarkSold: (DeviceDto) -> Unit,
    onStatusChange: (DeviceDto, String) -> Unit
) {
    val inStockCount = remember(group.devices) {
        group.devices.count { it.currentStatus.equals("IN_STOCK", ignoreCase = true) }
    }
    val repairCount = remember(group.devices) {
        group.devices.count { it.currentStatus.equals("UNDER_REPAIR", ignoreCase = true) }
    }
    val waitingCount = remember(group.devices) {
        group.devices.count { it.currentStatus.equals("WAITING_SHIPMENT", ignoreCase = true) }
    }
    val assignedCount = remember(group.devices) {
        group.devices.count { !it.currentOwnerName.isNullOrBlank() }
    }

    val colorGroups = remember(group.devices) {
        group.devices
            .groupBy { dev -> dev.color?.trim()?.takeIf { it.isNotBlank() } ?: "Unspecified Color" }
            .entries
            .sortedByDescending { it.value.size }
            .map { it.key to it.value }
    }
    val expandedColors = remember { mutableStateMapOf<String, Boolean>() }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isExpanded) 2.dp else 0.5.dp),
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = if (isExpanded) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Group Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpand() }
                    .padding(horizontal = 14.dp, vertical = 13.dp)
            ) {
                // Row 1: Device Icon + Full Model Name + Unit Count Pill + Expand Chevron
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhoneAndroid,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = group.model,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                group.capacity?.let { cap ->
                                    Text(
                                        text = cap,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (group.capacity != null && !group.variant.isNullOrBlank()) {
                                    Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                }
                                VariantBadge(group.variant)
                                if (colorGroups.size > 1) {
                                    Text(
                                        text = "• ${colorGroups.size} colors",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(percent = 50))
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${group.devices.size} ${if (group.devices.size == 1) "unit" else "units"}",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (isExpanded) "Collapse" else "Expand",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Row 2: Tinted Status & Custody Pills (hide redundant status pills when a specific status filter is active)
                if ((showStatusBadges && (inStockCount > 0 || waitingCount > 0 || repairCount > 0)) || assignedCount > 0) {
                    Spacer(modifier = Modifier.height(9.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (showStatusBadges && inStockCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(AccentEmerald.copy(alpha = 0.13f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "$inStockCount In Stock",
                                    color = AccentEmerald,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (showStatusBadges && waitingCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "$waitingCount Transit",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (showStatusBadges && repairCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "$repairCount Repair",
                                    color = MaterialTheme.colorScheme.tertiary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (assignedCount > 0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.11f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "$assignedCount Assigned",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Expanded Color Sub-Groups -> Device Rows
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                    colorGroups.forEach { (colorName, colorDevices) ->
                        val isColorExpanded = autoExpandColors ||
                            colorGroups.size == 1 ||
                            (expandedColors[colorName] == true)
                        ColorGroupSection(
                            colorName = colorName,
                            devices = colorDevices,
                            isExpanded = isColorExpanded,
                            showStatusBadges = showStatusBadges,
                            onToggleExpand = {
                                expandedColors[colorName] = !isColorExpanded
                            },
                            onSelectDevice = onSelectDevice,
                            onSwipeAssign = onSwipeAssign,
                            onSwipeMarkSold = onSwipeMarkSold,
                            onStatusChange = onStatusChange
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorGroupSection(
    colorName: String,
    devices: List<DeviceDto>,
    isExpanded: Boolean,
    showStatusBadges: Boolean = true,
    onToggleExpand: () -> Unit,
    onSelectDevice: (DeviceDto) -> Unit,
    onSwipeAssign: (DeviceDto) -> Unit,
    onSwipeMarkSold: (DeviceDto) -> Unit,
    onStatusChange: (DeviceDto, String) -> Unit
) {
    val swatchColor = remember(colorName) { resolveDeviceSwatchColor(colorName) }
    val inStockCount = remember(devices) {
        devices.count { it.currentStatus.equals("IN_STOCK", ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleExpand() }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(13.dp)
                        .clip(CircleShape)
                        .background(swatchColor)
                )
                Text(
                    text = colorName,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showStatusBadges && inStockCount > 0) {
                    Text(
                        text = "• $inStockCount in stock",
                        color = AccentEmerald,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(percent = 50))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "${devices.size}",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                devices.forEach { device ->
                    SwipeableDeviceRow(
                        onSwipeAssign = { onSwipeAssign(device) },
                        onSwipeMarkSold = { onSwipeMarkSold(device) }
                    ) {
                        GroupedDeviceRow(
                            device = device,
                            showStatusBadge = showStatusBadges,
                            onClick = { onSelectDevice(device) },
                            onStatusChange = { newStatus -> onStatusChange(device, newStatus) }
                        )
                    }
                }
            }
        }
    }
}

private fun resolveDeviceSwatchColor(colorName: String): Color {
    val lower = colorName.lowercase()
    return when {
        "black" in lower || "midnight" in lower || "graphite" in lower || "space" in lower -> Color(0xFF1F2937)
        "white" in lower || "starlight" in lower || "silver" in lower -> Color(0xFFE5E7EB)
        "natural" in lower || "desert" in lower || "titanium" in lower -> Color(0xFFA8A29E)
        "gold" in lower || "yellow" in lower -> Color(0xFFEAB308)
        "blue" in lower || "pacific" in lower || "sierra" in lower || "ultramarine" in lower -> Color(0xFF3B82F6)
        "green" in lower || "alpine" in lower || "teal" in lower -> Color(0xFF10B981)
        "purple" in lower || "deep" in lower -> Color(0xFF8B5CF6)
        "pink" in lower || "rose" in lower -> Color(0xFFEC4899)
        "red" in lower -> Color(0xFFEF4444)
        "orange" in lower -> Color(0xFFF97316)
        else -> Color(0xFF94A3B8)
    }
}

@Composable
private fun GroupedDeviceRow(
    device: DeviceDto,
    showStatusBadge: Boolean = true,
    onClick: () -> Unit,
    onStatusChange: (String) -> Unit
) {
    var expandedMenu by remember { mutableStateOf(false) }
    val batteryColor = when {
        device.batteryHealth == null -> MaterialTheme.colorScheme.onSurfaceVariant
        device.batteryHealth >= 90 -> AccentEmerald
        device.batteryHealth >= 80 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(
            0.75.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    CopyableText(label = "IMEI", value = device.imei)
                    val photoCount = device.allPhotos.size
                    if (photoCount > 0) {
                        DeviceCameraBadge(count = photoCount)
                    }
                }
                if (showStatusBadge) {
                    StatusBadge(device.currentStatus, device.statusDisplay)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Battery Health + Cycle Count + Owner (no redundant color name)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (device.batteryHealth != null || device.batteryCycle != null) {
                        val batteryText = buildString {
                            if (device.batteryHealth != null) {
                                append("🔋 ${device.batteryHealth}%")
                            }
                            if (device.batteryCycle != null) {
                                if (device.batteryHealth != null) append(" • ")
                                append("${device.batteryCycle}c")
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(batteryColor.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = batteryText,
                                color = batteryColor,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    val ownerName = device.currentOwnerName?.takeIf { it.isNotBlank() } ?: "Unassigned"
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = if (device.currentOwnerName.isNullOrBlank())
                                MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = ownerName,
                            color = if (device.currentOwnerName.isNullOrBlank())
                                MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.onSurface,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box {
                    Text(
                        text = "Status ▾",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { expandedMenu = true }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    DropdownMenu(
                        expanded = expandedMenu,
                        onDismissRequest = { expandedMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("In Stock", fontSize = 13.sp) },
                            onClick = {
                                expandedMenu = false
                                onStatusChange("IN_STOCK")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Under Repair", fontSize = 13.sp) },
                            onClick = {
                                expandedMenu = false
                                onStatusChange("UNDER_REPAIR")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Sold (Archive)", fontSize = 13.sp) },
                            onClick = {
                                expandedMenu = false
                                onStatusChange("SOLD")
                            }
                        )
                    }
                }
            }

            // Show Notes only if present
            val noteText = device.notes?.trim()
            if (!noteText.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = "📝 $noteText",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableDeviceRow(
    onSwipeAssign: () -> Unit,
    onSwipeMarkSold: () -> Unit,
    content: @Composable () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSwipeAssign()
                    false
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSwipeMarkSold()
                    false
                }
                SwipeToDismissBoxValue.Settled -> false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            val direction = dismissState.dismissDirection
            val isAssign = direction == SwipeToDismissBoxValue.StartToEnd
            val bgColor = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.primary
                SwipeToDismissBoxValue.EndToStart -> AccentEmerald
                SwipeToDismissBoxValue.Settled -> Color.Transparent
            }
            val alignment = if (isAssign) Alignment.CenterStart else Alignment.CenterEnd

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(bgColor)
                    .padding(horizontal = 16.dp),
                contentAlignment = alignment
            ) {
                if (direction != SwipeToDismissBoxValue.Settled) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isAssign) {
                            Icon(
                                imageVector = Icons.Default.PersonAdd,
                                contentDescription = "Assign Custody",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Assign Custody",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Text(
                                text = "Mark Sold",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                imageVector = Icons.Default.Sell,
                                contentDescription = "Mark Sold",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        content = { content() }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AssignCustodyBottomSheet(
    device: DeviceDto,
    users: List<UserDto>,
    onDismiss: () -> Unit,
    onSelectOwner: (Int?) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "Assign Device Custody",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "${device.model} • IMEI ${device.imei}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Unassign option
            val isCurrentlyUnassigned = device.currentOwner == null
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isCurrentlyUnassigned) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                        else MaterialTheme.colorScheme.surfaceContainerLow
                    )
                    .clickable { onSelectOwner(null) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Unassigned (Shop Stock)",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (isCurrentlyUnassigned) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            users.forEach { user ->
                val isSelected = device.currentOwner == user.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            else MaterialTheme.colorScheme.surfaceContainerLow
                        )
                        .clickable { onSelectOwner(user.id) }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = user.displayName.take(1).uppercase(),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                        Column {
                            Text(
                                text = user.displayName,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "@${user.username}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
