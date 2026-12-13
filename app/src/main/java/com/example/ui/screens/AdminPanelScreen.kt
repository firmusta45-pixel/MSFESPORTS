package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AdminSecurityConfig
import com.example.data.PublicAppConfig
import com.example.data.Tournament
import com.example.data.TournamentStatus
import com.example.data.TransactionStatus
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.WalletTransaction

private enum class AdminSection(val label: String) {
    DASHBOARD("Dashboard"),
    TOURNAMENTS("Tournaments"),
    DEPOSITS("Deposits"),
    WITHDRAWS("Withdraws"),
    USERS("Users"),
    SETTINGS("Settings")
}

@Composable
fun AdminPanelScreen(
    config: PublicAppConfig,
    adminSecurity: AdminSecurityConfig,
    tournamentsState: UiState<List<Tournament>>,
    transactionsState: UiState<List<WalletTransaction>>,
    usersState: UiState<List<UserProfile>>,
    isActionBusy: Boolean,
    onExitAdmin: () -> Unit,
    onSaveTournament: (
        existingId: String?, game: String, title: String, matchTime: String,
        prizePool: Long, perKill: Long, entryFee: Long, maxSlots: Long,
        roomId: String, roomPassword: String, status: String, onSuccess: () -> Unit
    ) -> Unit,
    onDeleteTournament: (String) -> Unit,
    onProcessDeposit: (WalletTransaction, Boolean) -> Unit,
    onProcessWithdraw: (WalletTransaction, Boolean) -> Unit,
    onUpdateUserBalance: (UserProfile, Long, () -> Unit) -> Unit,
    onToggleBanUser: (UserProfile) -> Unit,
    onSaveSettings: (
        appName: String, heroTitle: String, heroSubtitle: String, noticeText: String,
        adminUpiId: String, customQrUrl: String, supportLink: String,
        minDeposit: Long, minWithdraw: Long, adminPin: String
    ) -> Unit
) {
    var activeSection by remember { mutableStateOf(AdminSection.DASHBOARD) }
    var editingTournament by remember { mutableStateOf<Tournament?>(null) }
    var showCreateTournamentDialog by remember { mutableStateOf(false) }
    var editingBalanceUser by remember { mutableStateOf<UserProfile?>(null) }

    val tournaments = (tournamentsState as? UiState.Success)?.data.orEmpty()
    val transactions = (transactionsState as? UiState.Success)?.data.orEmpty()
    val users = (usersState as? UiState.Success)?.data.orEmpty()

    val deposits = remember(transactions) { transactions.filter { it.type == "deposit" } }
    val withdraws = remember(transactions) { transactions.filter { it.type == "withdraw" } }
    val pendingDepositsCount = remember(deposits) { deposits.count { it.status == "pending" } }
    val pendingWithdrawsCount = remember(withdraws) { withdraws.count { it.status == "pending" } }

    Column(modifier = Modifier.fillMaxSize()) {
        // Admin Top Bar Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = "Admin panel",
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${config.appName} Admin",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            OutlinedButton(
                onClick = onExitAdmin,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag("exit_admin_button")
            ) {
                Text(stringResource(R.string.exit_admin), style = MaterialTheme.typography.labelMedium)
            }
        }

        // Section Selector Pills
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(AdminSection.entries) { section ->
                val selected = activeSection == section
                val badge = when (section) {
                    AdminSection.DEPOSITS -> if (pendingDepositsCount > 0) " ($pendingDepositsCount)" else ""
                    AdminSection.WITHDRAWS -> if (pendingWithdrawsCount > 0) " ($pendingWithdrawsCount)" else ""
                    else -> ""
                }
                FilterChip(
                    selected = selected,
                    onClick = { activeSection = section },
                    label = { Text("${section.label}$badge", style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        containerColor = MaterialTheme.colorScheme.surface,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier.testTag("admin_tab_${section.name.lowercase()}")
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        when (activeSection) {
            AdminSection.DASHBOARD -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AdminStatCard(
                                label = "Players",
                                value = "${users.size}",
                                valueColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            AdminStatCard(
                                label = "Matches",
                                value = "${tournaments.size}",
                                valueColor = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AdminStatCard(
                                label = "Pending Deposits",
                                value = "$pendingDepositsCount",
                                valueColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            AdminStatCard(
                                label = "Pending Withdraws",
                                value = "$pendingWithdrawsCount",
                                valueColor = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Live Cloud Connected",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                                Text(
                                    text = "All changes to tournaments, Room IDs, UPI QR, announcements, and wallet balances sync instantly to every player's phone.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            AdminSection.TOURNAMENTS -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Button(
                            onClick = { showCreateTournamentDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("admin_add_tournament_button"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.add_tournament))
                        }
                    }
                    items(tournaments, key = { it.id }) { tourn ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${tourn.game.uppercase()} • ${tourn.status.uppercase()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    Text(
                                        text = "${tourn.filledSlots}/${tourn.maxSlots} Slots",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = tourn.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Entry: ₹${tourn.entryFee} | Prize: ₹${tourn.prizePool} | Room: ${tourn.roomId.ifBlank { "Not Set" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { editingTournament = tourn },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Edit", modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Edit / Room ID")
                                    }
                                    IconButton(
                                        onClick = { onDeleteTournament(tourn.id) },
                                        enabled = !isActionBusy
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Delete,
                                            contentDescription = "Delete tournament",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AdminSection.DEPOSITS -> {
                AdminTransactionQueue(
                    items = deposits,
                    emptyTitle = "No Deposit Requests",
                    approveLabel = "Approve & Credit",
                    rejectLabel = "Reject",
                    isActionBusy = isActionBusy,
                    onAction = onProcessDeposit
                )
            }

            AdminSection.WITHDRAWS -> {
                AdminTransactionQueue(
                    items = withdraws,
                    emptyTitle = "No Withdrawal Requests",
                    approveLabel = "Mark Paid",
                    rejectLabel = "Reject & Refund",
                    isActionBusy = isActionBusy,
                    onAction = onProcessWithdraw
                )
            }

            AdminSection.USERS -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (users.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Filled.People,
                                title = "No Players Yet",
                                subtitle = "Players who sign in with Google will appear here."
                            )
                        }
                    } else {
                        items(users, key = { it.userId }) { user ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                shape = MaterialTheme.shapes.large
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = user.displayName,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                if (user.banned) {
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Surface(
                                                        color = MaterialTheme.colorScheme.errorContainer,
                                                        shape = RoundedCornerShape(4.dp)
                                                    ) {
                                                        Text(
                                                            text = "BANNED",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.error,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = "Phone: ${user.phoneNumber.ifBlank { "Not added yet" }} • UID: ${user.gameUid}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (user.phoneNumber.isBlank()) {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                } else {
                                                    MaterialTheme.colorScheme.secondary
                                                }
                                            )
                                            if (user.email.isNotBlank()) {
                                                Text(
                                                    text = user.email,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Text(
                                            text = "₹${user.walletBalance}",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { editingBalanceUser = user },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Edit Balance")
                                        }
                                        Button(
                                            onClick = { onToggleBanUser(user) },
                                            enabled = !isActionBusy,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (user.banned) {
                                                    MaterialTheme.colorScheme.tertiary
                                                } else {
                                                    MaterialTheme.colorScheme.errorContainer
                                                },
                                                contentColor = if (user.banned) {
                                                    MaterialTheme.colorScheme.onTertiary
                                                } else {
                                                    MaterialTheme.colorScheme.onErrorContainer
                                                }
                                            )
                                        ) {
                                            Text(if (user.banned) "Unban" else "Ban")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AdminSection.SETTINGS -> {
                AdminSettingsEditor(
                    config = config,
                    currentPin = adminSecurity.adminPin,
                    isActionBusy = isActionBusy,
                    onSave = onSaveSettings
                )
            }
        }
    }

    if (showCreateTournamentDialog || editingTournament != null) {
        TournamentEditorDialog(
            initial = editingTournament,
            isActionBusy = isActionBusy,
            onDismiss = {
                showCreateTournamentDialog = false
                editingTournament = null
            },
            onSave = { game, title, time, prize, perKill, entry, maxSlots, roomId, roomPass, status ->
                onSaveTournament(
                    editingTournament?.id, game, title, time, prize, perKill, entry,
                    maxSlots, roomId, roomPass, status
                ) {
                    showCreateTournamentDialog = false
                    editingTournament = null
                }
            }
        )
    }

    val userForBal = editingBalanceUser
    if (userForBal != null) {
        EditBalanceDialog(
            user = userForBal,
            isActionBusy = isActionBusy,
            onDismiss = { editingBalanceUser = null },
            onConfirm = { newBal ->
                onUpdateUserBalance(userForBal, newBal) {
                    editingBalanceUser = null
                }
            }
        )
    }
}

@Composable
private fun AdminStatCard(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = valueColor
            )
        }
    }
}

@Composable
private fun AdminTransactionQueue(
    items: List<WalletTransaction>,
    emptyTitle: String,
    approveLabel: String,
    rejectLabel: String,
    isActionBusy: Boolean,
    onAction: (WalletTransaction, Boolean) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (items.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Check,
                    title = emptyTitle,
                    subtitle = "Incoming requests from players will appear here live."
                )
            }
        } else {
            items(items, key = { it.id }) { tx ->
                val status = TransactionStatus.fromRaw(tx.status)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "₹${tx.amount} • ${tx.userName}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            StatusBadge(status = status)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${tx.userEmail} | ${tx.detail}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (status == TransactionStatus.PENDING) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onAction(tx, true) },
                                    enabled = !isActionBusy,
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.tertiary,
                                        contentColor = MaterialTheme.colorScheme.onTertiary
                                    )
                                ) {
                                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(approveLabel, style = MaterialTheme.typography.labelMedium)
                                }
                                Button(
                                    onClick = { onAction(tx, false) },
                                    enabled = !isActionBusy,
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(rejectLabel, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminSettingsEditor(
    config: PublicAppConfig,
    currentPin: String,
    isActionBusy: Boolean,
    onSave: (
        appName: String, heroTitle: String, heroSubtitle: String, noticeText: String,
        adminUpiId: String, customQrUrl: String, supportLink: String,
        minDeposit: Long, minWithdraw: Long, adminPin: String
    ) -> Unit
) {
    var appName by remember { mutableStateOf(config.appName) }
    var heroTitle by remember { mutableStateOf(config.heroTitle) }
    var heroSubtitle by remember { mutableStateOf(config.heroSubtitle) }
    var noticeText by remember { mutableStateOf(config.noticeText) }
    var adminUpiId by remember { mutableStateOf(config.adminUpiId) }
    var customQrUrl by remember { mutableStateOf(config.customQrUrl) }
    var supportLink by remember { mutableStateOf(config.supportLink) }
    var minDeposit by remember { mutableStateOf(config.minDeposit.toString()) }
    var minWithdraw by remember { mutableStateOf(config.minWithdraw.toString()) }
    var adminPin by remember { mutableStateOf(currentPin) }

    LaunchedEffect(config, currentPin) {
        appName = config.appName
        heroTitle = config.heroTitle
        heroSubtitle = config.heroSubtitle
        noticeText = config.noticeText
        adminUpiId = config.adminUpiId
        customQrUrl = config.customQrUrl
        supportLink = config.supportLink
        minDeposit = config.minDeposit.toString()
        minWithdraw = config.minWithdraw.toString()
        adminPin = currentPin
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "App Branding, UPI QR & Limits",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = appName,
                        onValueChange = { appName = it },
                        label = { Text("App Display Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = heroTitle,
                        onValueChange = { heroTitle = it },
                        label = { Text("Hero Banner Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = heroSubtitle,
                        onValueChange = { heroSubtitle = it },
                        label = { Text("Hero Banner Subtitle") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = noticeText,
                        onValueChange = { noticeText = it },
                        label = { Text("Scrolling Announcement Notice") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = adminUpiId,
                        onValueChange = { adminUpiId = it },
                        label = { Text("Admin Deposit UPI ID (Auto-generates QR)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = customQrUrl,
                        onValueChange = { customQrUrl = it },
                        label = { Text("Custom QR Image URL (Blank = Auto QR)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = supportLink,
                        onValueChange = { supportLink = it },
                        label = { Text("Support URL (WhatsApp / Telegram)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = minDeposit,
                            onValueChange = { minDeposit = it.filter { c -> c.isDigit() } },
                            label = { Text("Min Deposit (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = minWithdraw,
                            onValueChange = { minWithdraw = it.filter { c -> c.isDigit() } },
                            label = { Text("Min Withdraw (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = adminPin,
                        onValueChange = { adminPin = it },
                        label = { Text("Admin Lock PIN (4-12 chars)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = {
                            onSave(
                                appName,
                                heroTitle,
                                heroSubtitle,
                                noticeText,
                                adminUpiId,
                                customQrUrl,
                                supportLink,
                                minDeposit.toLongOrNull() ?: 10L,
                                minWithdraw.toLongOrNull() ?: 50L,
                                adminPin
                            )
                        },
                        enabled = !isActionBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("admin_save_settings_button")
                    ) {
                        Text(stringResource(R.string.save_settings))
                    }
                }
            }
        }
    }
}

@Composable
private fun TournamentEditorDialog(
    initial: Tournament?,
    isActionBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        game: String, title: String, matchTime: String,
        prizePool: Long, perKill: Long, entryFee: Long, maxSlots: Long,
        roomId: String, roomPassword: String, status: String
    ) -> Unit
) {
    var game by remember { mutableStateOf(initial?.game ?: "BGMI") }
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var matchTime by remember { mutableStateOf(initial?.matchTime ?: "Today, 8:00 PM") }
    var prizePool by remember { mutableStateOf((initial?.prizePool ?: 1000L).toString()) }
    var perKill by remember { mutableStateOf((initial?.perKill ?: 20L).toString()) }
    var entryFee by remember { mutableStateOf((initial?.entryFee ?: 50L).toString()) }
    var maxSlots by remember { mutableStateOf((initial?.maxSlots ?: 48L).toString()) }
    var roomId by remember { mutableStateOf(initial?.roomId ?: "") }
    var roomPassword by remember { mutableStateOf(initial?.roomPassword ?: "") }
    var status by remember { mutableStateOf(initial?.status ?: "open") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initial == null) "Add New Tournament" else "Edit Tournament & Room ID")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = game,
                    onValueChange = { game = it },
                    label = { Text("Game (BGMI / Free Fire / Ludo)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Match Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = matchTime,
                    onValueChange = { matchTime = it },
                    label = { Text("Date & Time") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = prizePool,
                        onValueChange = { prizePool = it.filter { c -> c.isDigit() } },
                        label = { Text("Prize (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = perKill,
                        onValueChange = { perKill = it.filter { c -> c.isDigit() } },
                        label = { Text("Per Kill (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = entryFee,
                        onValueChange = { entryFee = it.filter { c -> c.isDigit() } },
                        label = { Text("Entry (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = maxSlots,
                        onValueChange = { maxSlots = it.filter { c -> c.isDigit() } },
                        label = { Text("Max Slots") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = roomId,
                        onValueChange = { roomId = it },
                        label = { Text("Room ID") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = roomPassword,
                        onValueChange = { roomPassword = it },
                        label = { Text("Password") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TournamentStatus.entries.forEach { st ->
                        FilterChip(
                            selected = status == st.raw,
                            onClick = { status = st.raw },
                            label = { Text(st.label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        game,
                        title,
                        matchTime,
                        prizePool.toLongOrNull() ?: 0L,
                        perKill.toLongOrNull() ?: 0L,
                        entryFee.toLongOrNull() ?: 0L,
                        maxSlots.toLongOrNull() ?: 48L,
                        roomId,
                        roomPassword,
                        status
                    )
                },
                enabled = !isActionBusy
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun EditBalanceDialog(
    user: UserProfile,
    isActionBusy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    var balInput by remember { mutableStateOf(user.walletBalance.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Player Balance") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${user.displayName} (${user.phoneNumber.ifBlank { user.email }})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = balInput,
                    onValueChange = { balInput = it.filter { c -> c.isDigit() } },
                    label = { Text("New Wallet Balance (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(balInput.toLongOrNull() ?: 0L) },
                enabled = !isActionBusy
            ) {
                Text("Update")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
