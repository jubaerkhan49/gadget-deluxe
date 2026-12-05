package com.imei.inventory.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imei.inventory.data.model.DeviceDto
import com.imei.inventory.data.model.UserDto
import com.imei.inventory.ui.components.CopyableText
import com.imei.inventory.ui.components.DeviceCameraBadge
import com.imei.inventory.ui.components.DevicePhotoStrip
import com.imei.inventory.ui.components.StatusBadge
import com.imei.inventory.ui.components.VariantBadge
import com.imei.inventory.ui.theme.*

@Composable
fun DeviceDetailDialog(
    device: DeviceDto,
    users: List<UserDto> = emptyList(),
    isAdmin: Boolean = true,
    token: String = "",
    onDeviceUpdated: ((DeviceDto) -> Unit)? = null,
    onDismiss: () -> Unit,
    onStatusChange: (String) -> Unit = {},
    onOwnerChange: (newOwnerId: Int?, newOwnerName: String?) -> Unit = { _, _ -> },
    onUpdateSpecs: (Map<String, Any?>) -> Unit = {},
    onDelete: () -> Unit = {},
    onOpenMarkSold: ((DeviceDto) -> Unit)? = null
) {
    var currentDevice by remember(device) { mutableStateOf(device) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showOwnerDropdown by remember { mutableStateOf(false) }
    var showEditSpecsDialog by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        title = {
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
                        text = currentDevice.model,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                    val photoCount = currentDevice.allPhotos.size
                    if (photoCount > 0) {
                        DeviceCameraBadge(count = photoCount)
                    }
                }
                VariantBadge(currentDevice.variant)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val isSold = device.currentStatus == "SOLD"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Current Status:", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    StatusBadge(device.currentStatus, device.statusDisplay)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                // Identifiers (IMEI only, Serial Number removed)
                CopyableText(label = "Primary IMEI", value = device.imei)
                if (!device.imei2.isNullOrBlank()) CopyableText(label = "IMEI 2", value = device.imei2)
                if (!device.meid.isNullOrBlank()) CopyableText(label = "MEID", value = device.meid)

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                // Specs (Compact 2-column layout)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Storage:", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        Text(device.capacity ?: "N/A", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Color:", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        Text(device.color ?: "N/A", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    val batteryStr = if (device.batteryHealth != null) {
                        "${device.batteryHealth}%" + if (device.batteryCycle != null) " (${device.batteryCycle}c)" else ""
                    } else "N/A"
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Battery:", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        Text(batteryStr, color = AccentEmerald, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    }
                    device.buyingPrice?.let { price ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Buying:", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            Text("BDT $price", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        }
                    }
                }
                device.sellingPrice?.let { sPrice ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Selling Price:", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        Text("BDT $sPrice", color = AccentBlue, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                if (!device.simLockStatus.isNullOrBlank()) {
                    val isUnlocked = device.simLockStatus.contains("unlocked", ignoreCase = true)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("SIM Lock:", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            Text(
                                device.simLockStatus,
                                color = if (isUnlocked) AccentEmerald else AccentRose,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                        if (!device.carrierPolicy.isNullOrBlank()) {
                            Text(
                                device.carrierPolicy,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Interactive Assigned to Row with Dropdown Picker (Admin only) or Read-only (Staff)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Assigned to:", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    
                    if (isAdmin) {
                        Box {
                            Surface(
                                onClick = { showOwnerDropdown = true },
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = device.currentOwnerName ?: "Unassigned",
                                        color = if (device.currentOwnerName != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    )
                                    Text(
                                        text = "▾",
                                        color = MaterialTheme.colorScheme.primary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = showOwnerDropdown,
                                onDismissRequest = { showOwnerDropdown = false },
                                modifier = Modifier.background(MaterialTheme.colorScheme.surface)
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "-- Unassigned (None) --",
                                            color = MaterialTheme.colorScheme.error,
                                            fontWeight = if (device.currentOwnerName == null) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        showOwnerDropdown = false
                                        onOwnerChange(null, null)
                                    }
                                )

                                val filteredUsers = users.filter {
                                    !it.username.equals("admin", ignoreCase = true) &&
                                    !it.username.equals("ochi", ignoreCase = true)
                                }
                                if (filteredUsers.isNotEmpty()) {
                                    HorizontalDivider()
                                    filteredUsers.forEach { user ->
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = user.username,
                                                        color = if (user.username == device.currentOwnerName) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                        fontWeight = if (user.username == device.currentOwnerName) FontWeight.Bold else FontWeight.Medium
                                                    )
                                                    user.role?.let { role ->
                                                        Text(
                                                            text = role.lowercase().replaceFirstChar { it.uppercase() },
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            fontSize = 11.sp,
                                                            modifier = Modifier.padding(start = 8.dp)
                                                        )
                                                    }
                                                }
                                            },
                                            onClick = {
                                                showOwnerDropdown = false
                                                onOwnerChange(user.id, user.username)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = device.currentOwnerName ?: "Unassigned",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }

                if (isAdmin) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    // Quick Status Changer with dynamic active color feedback
                    val isStock = device.currentStatus == "IN_STOCK"
                    val isRepair = device.currentStatus in listOf("UNDER_REPAIR", "REPAIR")

                    Text("Update Device Status:", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = { onStatusChange("IN_STOCK") },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isStock) AccentEmerald else AccentEmerald.copy(alpha = 0.12f)
                            ),
                            shape = RoundedCornerShape(percent = 50),
                            modifier = Modifier.weight(1f).height(30.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (isStock) "✓ In Stock" else "In Stock",
                                color = if (isStock) Color.White else AccentEmerald,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Button(
                            onClick = { onStatusChange("UNDER_REPAIR") },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRepair) AccentAmber else AccentAmber.copy(alpha = 0.12f)
                            ),
                            shape = RoundedCornerShape(percent = 50),
                            modifier = Modifier.weight(1f).height(30.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (isRepair) "✓ Repair" else "Repair",
                                color = if (isRepair) Color.White else AccentAmber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Button(
                            onClick = { onStatusChange("SOLD") },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSold) AccentBlue else AccentBlue.copy(alpha = 0.12f)
                            ),
                            shape = RoundedCornerShape(percent = 50),
                            modifier = Modifier.weight(1f).height(30.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (isSold) "✓ Sold" else "Sold",
                                color = if (isSold) Color.White else AccentBlue,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // If Sold, render Selling Price input box
                if (isSold) {
                    var sellingPriceInput by remember(device.sellingPrice) {
                        mutableStateOf(
                            device.sellingPrice?.let {
                                if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()
                            } ?: ""
                        )
                    }
                    var isSaved by remember { mutableStateOf(false) }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AccentBlue.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Selling Price:",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = sellingPriceInput,
                                onValueChange = { 
                                    sellingPriceInput = it
                                    isSaved = false
                                },
                                placeholder = { Text("e.g. 75000") },
                                prefix = { Text("BDT ", fontWeight = FontWeight.Bold, color = AccentBlue, fontSize = 13.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            Button(
                                onClick = {
                                    val sp = sellingPriceInput.toDoubleOrNull()
                                    onUpdateSpecs(mapOf("selling_price" to sp, "current_status" to "SOLD"))
                                    isSaved = true
                                },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isSaved) AccentEmerald else AccentBlue
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = if (isSaved) "Saved ✓" else "Save",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }

                // Notes Section (below Update Device Status)
                if (!device.notes.isNullOrBlank() || (device.isB2B && !device.b2bIssueNotes.isNullOrBlank())) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                RoundedCornerShape(10.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Notes / Remarks:",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (!device.notes.isNullOrBlank()) {
                            Text(
                                text = device.notes,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                lineHeight = 18.sp
                            )
                        }
                        if (device.isB2B && !device.b2bIssueNotes.isNullOrBlank()) {
                            Text(
                                text = "B2B Issue: ${device.b2bIssueNotes}",
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Condition Photos Section
                DevicePhotoStrip(
                    device = currentDevice,
                    token = token,
                    isAdmin = isAdmin,
                    onDeviceUpdated = { updated ->
                        currentDevice = updated
                        onDeviceUpdated?.invoke(updated)
                    }
                )
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (isAdmin) Arrangement.SpaceBetween else Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isAdmin) {
                    Surface(
                        onClick = { showDeleteConfirm = true },
                        shape = RoundedCornerShape(percent = 50),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete Device",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { showEditSpecsDialog = true },
                            shape = RoundedCornerShape(percent = 50),
                            modifier = Modifier.height(32.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Edit",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }

                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(percent = 50),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier.height(32.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Done",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!device.currentStatus.equals("SOLD", ignoreCase = true) &&
                            !device.currentStatus.equals("PENDING_SALE", ignoreCase = true) &&
                            onOpenMarkSold != null
                        ) {
                            Button(
                                onClick = {
                                    onDismiss()
                                    onOpenMarkSold(device)
                                },
                                shape = RoundedCornerShape(percent = 50),
                                colors = ButtonDefaults.buttonColors(containerColor = AccentEmerald),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Mark as Sold",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp
                                )
                            }
                        }

                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(percent = 50),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Close",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        },
        dismissButton = null
    )

    if (showEditSpecsDialog) {
        EditDeviceSpecsDialog(
            device = device,
            onDismiss = { showEditSpecsDialog = false },
            onSave = { updates ->
                onUpdateSpecs(updates)
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Delete Device?", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) },
            text = { Text("Are you sure you want to delete ${device.model} (${device.imei})? This cannot be undone.", color = MaterialTheme.colorScheme.onSurfaceVariant) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Yes, Delete", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}

@Composable
fun EditDeviceSpecsDialog(
    device: DeviceDto,
    onDismiss: () -> Unit,
    onSave: (Map<String, Any?>) -> Unit
) {
    var batteryHealth by remember { mutableStateOf(device.batteryHealth?.toString() ?: "") }
    var batteryCycle by remember { mutableStateOf(device.batteryCycle?.toString() ?: "") }
    var capacity by remember { mutableStateOf(device.capacity ?: "") }
    var color by remember { mutableStateOf(device.color ?: "") }
    var buyingPrice by remember {
        mutableStateOf(
            device.buyingPrice?.let {
                if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()
            } ?: ""
        )
    }
    var sellingPrice by remember {
        mutableStateOf(
            device.sellingPrice?.let {
                if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()
            } ?: ""
        )
    }
    var notes by remember { mutableStateOf(device.notes ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        title = {
            Column {
                Text(
                    text = "Edit Device Specs",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                Text(
                    text = "${device.model} (${device.imei})",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = batteryHealth,
                    onValueChange = { if (it.length <= 3 && it.all { c -> c.isDigit() }) batteryHealth = it },
                    label = { Text("Battery Health (%)") },
                    placeholder = { Text("e.g. 95") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = batteryCycle,
                    onValueChange = { if (it.all { c -> c.isDigit() }) batteryCycle = it },
                    label = { Text("Battery Cycle Count") },
                    placeholder = { Text("e.g. 120") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = capacity,
                    onValueChange = { capacity = it },
                    label = { Text("Storage Capacity") },
                    placeholder = { Text("e.g. 256GB") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = color,
                    onValueChange = { color = it },
                    label = { Text("Color") },
                    placeholder = { Text("e.g. Natural Titanium") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = buyingPrice,
                    onValueChange = { buyingPrice = it },
                    label = { Text("Buying Price (BDT)") },
                    placeholder = { Text("e.g. 71700") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                if (device.currentStatus == "SOLD") {
                    OutlinedTextField(
                        value = sellingPrice,
                        onValueChange = { sellingPrice = it },
                        label = { Text("Selling Price (BDT)") },
                        placeholder = { Text("e.g. 75000") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes / Remarks") },
                    placeholder = { Text("e.g. Camera lens replaced, minor scratch...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val updates = mutableMapOf<String, Any?>()
                    updates["battery_health"] = batteryHealth.toIntOrNull()
                    updates["battery_cycle"] = batteryCycle.toIntOrNull()
                    updates["capacity"] = capacity.trim().ifEmpty { null }
                    updates["color"] = color.trim().ifEmpty { null }
                    updates["buying_price"] = buyingPrice.toDoubleOrNull()
                    if (device.currentStatus == "SOLD") {
                        updates["selling_price"] = sellingPrice.toDoubleOrNull()
                    }
                    updates["notes"] = notes.trim().ifEmpty { null }

                    onSave(updates)
                    onDismiss()
                },
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("Save Changes", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

