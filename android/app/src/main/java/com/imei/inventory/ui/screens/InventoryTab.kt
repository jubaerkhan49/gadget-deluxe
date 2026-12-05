package com.imei.inventory.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imei.inventory.data.model.DeviceDto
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
    onOpenAddDevice: () -> Unit
) {
    // 0 = Active Inventory, 1 = B2B Wholesale, 2 = Archive / Sold
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedVariantFilter by remember { mutableStateOf<String?>(null) }
    var selectedOwnerFilter by remember { mutableStateOf<String?>(null) }
    val selectedStatusFilter by viewModel.selectedStatusFilter.collectAsState()

    val devices by viewModel.devices.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    val activeCount = remember(devices) {
        devices.count { !it.currentStatus.equals("SOLD", ignoreCase = true) && !it.isB2B }
    }
    val b2bCount = remember(devices) {
        devices.count { it.isB2B }
    }
    val archiveCount = remember(devices) {
        devices.count { it.currentStatus.equals("SOLD", ignoreCase = true) }
    }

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
            if (selectedTab == 0 || selectedTab == 1) {
                FloatingActionButton(
                    onClick = onOpenAddDevice,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.size(56.dp)
                ) {
                    Text("+", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            // Top Segmented Pill Toggle: [ Active | B2B | Archive ]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Active Inventory Tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(percent = 50))
                        .background(
                            if (selectedTab == 0) MaterialTheme.colorScheme.primary
                            else Color.Transparent
                        )
                        .clickable {
                            selectedTab = 0
                            viewModel.setStatusFilter(null)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Active ($activeCount)",
                        color = if (selectedTab == 0) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium
                    )
                }

                // B2B Wholesale Tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(percent = 50))
                        .background(
                            if (selectedTab == 1) MaterialTheme.colorScheme.primary
                            else Color.Transparent
                        )
                        .clickable {
                            selectedTab = 1
                            viewModel.setStatusFilter(null)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "B2B ($b2bCount)",
                        color = if (selectedTab == 1) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium
                    )
                }

                // Archive / Sold Tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(percent = 50))
                        .background(
                            if (selectedTab == 2) MaterialTheme.colorScheme.primary
                            else Color.Transparent
                        )
                        .clickable {
                            selectedTab = 2
                            viewModel.setStatusFilter(null)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Archive ($archiveCount)",
                        color = if (selectedTab == 2) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        fontWeight = if (selectedTab == 2) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Search Input (M3 Expressive Pill)
            ExpressiveSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = if (selectedTab == 0) "Search Active IMEI, Model, Owner..." else "Search Sold Archive IMEI, Model..."
            )

            Spacer(modifier = Modifier.height(8.dp))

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

            // Results count + reset button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${filteredDevices.size} ${if (selectedTab == 0) "Active" else "Archived"} Devices Listed",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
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
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Compact Devices List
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
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredDevices) { device ->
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
                }
            }
        }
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
