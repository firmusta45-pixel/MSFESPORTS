package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOut
import com.example.data.MsfRepository
import com.example.data.UiState
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CompletePhoneSetupScreen
import com.example.ui.screens.MatchesHomeScreen
import com.example.ui.screens.MyGamesScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.WalletScreen
import com.example.ui.theme.MsfTheme
import com.example.ui.theme.NoticeAmberText
import com.example.viewmodel.MsfViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MsfTheme {
                AppContent()
            }
        }
    }
}

private enum class MainTab(
    val titleRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTagName: String
) {
    MATCHES(R.string.tab_matches, Icons.Filled.EmojiEvents, Icons.Outlined.EmojiEvents, "nav_matches"),
    MY_GAMES(R.string.tab_my_games, Icons.Filled.SportsEsports, Icons.Outlined.SportsEsports, "nav_my_games"),
    WALLET(R.string.tab_wallet, Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, "nav_wallet"),
    PROFILE(R.string.tab_profile, Icons.Filled.Person, Icons.Outlined.Person, "nav_profile")
}

@Composable
fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var pendingDisplayName by remember { mutableStateOf("") }
    var pendingPhoneNumber by remember { mutableStateOf("") }
    var pendingGameUid by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
            if (auth.currentUser == null) {
                pendingDisplayName = ""
                pendingPhoneNumber = ""
                pendingGameUid = ""
            }
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { displayName, phone, gameUid ->
                pendingDisplayName = displayName
                pendingPhoneNumber = phone
                pendingGameUid = gameUid
                currentUser = Firebase.auth.currentUser
            }
        )
    } else {
        key(user.uid) {
            MsfAuthenticatedShell(
                currentUserId = user.uid,
                initialDisplayName = pendingDisplayName,
                initialPhoneNumber = pendingPhoneNumber,
                initialGameUid = pendingGameUid
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MsfAuthenticatedShell(
    currentUserId: String,
    initialDisplayName: String,
    initialPhoneNumber: String,
    initialGameUid: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: MsfViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                MsfViewModel(
                    repository = MsfRepository(db),
                    currentUserId = currentUserId,
                    initialDisplayName = initialDisplayName,
                    initialPhoneNumber = initialPhoneNumber,
                    initialGameUid = initialGameUid
                )
            }
        }
    )

    val config by viewModel.publicConfig.collectAsStateWithLifecycle()
    val adminSecurity by viewModel.adminSecurity.collectAsStateWithLifecycle()
    val userProfileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val tournamentsState by viewModel.publicTournaments.collectAsStateWithLifecycle()
    val joinedMatches by viewModel.joinedMatches.collectAsStateWithLifecycle()
    val transactionsState by viewModel.userTransactions.collectAsStateWithLifecycle()

    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val isProfileSynced by viewModel.isProfileSynced.collectAsStateWithLifecycle()
    val isAdminPanelOpen by viewModel.isAdminPanelOpen.collectAsStateWithLifecycle()
    val adminUsersState by viewModel.adminUsers.collectAsStateWithLifecycle()
    val adminTxState by viewModel.adminTransactions.collectAsStateWithLifecycle()
    val adminTournState by viewModel.adminTournaments.collectAsStateWithLifecycle()
    val isActionBusy by viewModel.isActionBusy.collectAsStateWithLifecycle()

    val userProfile = (userProfileState as? UiState.Success)?.data
    val needsPhoneOnboarding = isProfileSynced && userProfile != null && userProfile.phoneNumber.isBlank() && !userProfile.banned
    var selectedTab by rememberSaveable { mutableStateOf(MainTab.MATCHES) }
    var showPinDialog by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }

    val snackbarHostState = remember { SnackbarHostState() }
    var lastErrorToast by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            lastErrorToast = event.isError
            snackbarHostState.showSnackbar(event.message)
        }
    }

    // BackHandler for Admin Panel or secondary tabs
    BackHandler(enabled = isAdminPanelOpen || selectedTab != MainTab.MATCHES) {
        if (isAdminPanelOpen) {
            viewModel.closeAdminPanel()
        } else {
            selectedTab = MainTab.MATCHES
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = if (lastErrorToast) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.tertiaryContainer
                        },
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            topBar = {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_msf_launcher_fg_1797148555440),
                                    contentDescription = "MSF brand icon",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = config.appName.ifBlank { "MSF" },
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    Text(
                                        text = "● LIVE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }
                        },
                        actions = {
                            if (!isAdminPanelOpen && !needsPhoneOnboarding) {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .padding(end = 6.dp)
                                        .clickable { selectedTab = MainTab.WALLET }
                                        .testTag("header_wallet_chip")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.AccountBalanceWallet,
                                            contentDescription = "Wallet balance",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = "₹${userProfile?.walletBalance ?: 0}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                            if (isAdmin) {
                                IconButton(
                                    onClick = {
                                        if (isAdminPanelOpen) {
                                            viewModel.closeAdminPanel()
                                        } else {
                                            pinInput = ""
                                            showPinDialog = true
                                        }
                                    },
                                    modifier = Modifier.testTag("admin_toggle_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AdminPanelSettings,
                                        contentDescription = stringResource(R.string.admin_panel),
                                        tint = if (isAdminPanelOpen) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        }
                                    )
                                }
                            }
                        }
                    )

                    // Scrolling Announcement Marquee Bar
                    if (!isAdminPanelOpen && !needsPhoneOnboarding && config.noticeText.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Campaign,
                                contentDescription = "Announcement",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = config.noticeText,
                                style = MaterialTheme.typography.bodySmall,
                                color = NoticeAmberText,
                                maxLines = 1,
                                modifier = Modifier
                                    .weight(1f)
                                    .basicMarquee()
                            )
                        }
                    }
                }
            },
            bottomBar = {
                if (!useRail && !isAdminPanelOpen && !needsPhoneOnboarding) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.titleRes)
                                    )
                                },
                                label = { Text(stringResource(tab.titleRes), style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag(tab.testTagName)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && !isAdminPanelOpen && !needsPhoneOnboarding) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.titleRes)
                                    )
                                },
                                label = { Text(stringResource(tab.titleRes), style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag(tab.testTagName)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(max = 680.dp)
                            .fillMaxWidth()
                    ) {
                        if (userProfile?.banned == true && !isAdmin) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Account Suspended",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.size(10.dp))
                                Text(
                                    text = stringResource(R.string.suspended_notice),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.size(20.dp))
                                Button(onClick = { signOut(credentialManager, scope) }) {
                                    Text(stringResource(R.string.sign_out))
                                }
                            }
                        } else if (needsPhoneOnboarding && userProfile != null) {
                            CompletePhoneSetupScreen(
                                displayName = userProfile.displayName,
                                initialGameUid = userProfile.gameUid,
                                isActionBusy = isActionBusy,
                                onSubmit = { phone, gameUid ->
                                    viewModel.updateProfile(
                                        displayName = userProfile.displayName,
                                        phoneNumber = phone,
                                        gameUid = gameUid.ifBlank { userProfile.gameUid }
                                    )
                                },
                                onSignOut = { signOut(credentialManager, scope) }
                            )
                        } else if (isAdminPanelOpen && isAdmin) {
                            AdminPanelScreen(
                                config = config,
                                adminSecurity = adminSecurity,
                                tournamentsState = adminTournState,
                                transactionsState = adminTxState,
                                usersState = adminUsersState,
                                isActionBusy = isActionBusy,
                                onExitAdmin = { viewModel.closeAdminPanel() },
                                onSaveTournament = { id, game, title, time, prize, perKill, entry, slots, rId, rPass, status, onDone ->
                                    viewModel.saveTournament(
                                        id, game, title, time, prize, perKill, entry, slots, rId, rPass, status, onDone
                                    )
                                },
                                onDeleteTournament = { viewModel.deleteTournament(it) },
                                onProcessDeposit = { tx, approve -> viewModel.processDeposit(tx, approve) },
                                onProcessWithdraw = { tx, approve -> viewModel.processWithdraw(tx, approve) },
                                onUpdateUserBalance = { u, bal, onDone -> viewModel.adminUpdateUserBalance(u, bal, onDone) },
                                onToggleBanUser = { viewModel.adminToggleBanUser(it) },
                                onSaveSettings = { appName, hTitle, hSub, notice, upi, qr, support, minD, minW, pin ->
                                    viewModel.saveAppSettings(appName, hTitle, hSub, notice, upi, qr, support, minD, minW, pin)
                                }
                            )
                        } else {
                            when (selectedTab) {
                                MainTab.MATCHES -> MatchesHomeScreen(
                                    config = config,
                                    tournamentsState = tournamentsState,
                                    joinedMatches = joinedMatches,
                                    isActionBusy = isActionBusy,
                                    onJoinTournament = { match ->
                                        viewModel.joinTournament(match) {
                                            selectedTab = MainTab.WALLET
                                        }
                                    }
                                )

                                MainTab.MY_GAMES -> MyGamesScreen(
                                    tournamentsState = tournamentsState,
                                    joinedMatches = joinedMatches,
                                    userProfile = userProfile,
                                    onCopiedMessage = { viewModel.emitToast(it) }
                                )

                                MainTab.WALLET -> WalletScreen(
                                    config = config,
                                    userProfile = userProfile,
                                    transactionsState = transactionsState,
                                    isActionBusy = isActionBusy,
                                    onSubmitDeposit = { amt, utr, clear ->
                                        viewModel.submitDeposit(amt, utr, clear)
                                    },
                                    onSubmitWithdraw = { amt, upi, clear ->
                                        viewModel.submitWithdraw(amt, upi, clear)
                                    },
                                    onMessage = { msg, err -> viewModel.emitToast(msg, err) }
                                )

                                MainTab.PROFILE -> ProfileScreen(
                                    config = config,
                                    userProfile = userProfile,
                                    isAdmin = isAdmin,
                                    isActionBusy = isActionBusy,
                                    onSaveProfile = { name, phone, uid ->
                                        viewModel.updateProfile(name, phone, uid)
                                    },
                                    onOpenAdmin = {
                                        pinInput = ""
                                        showPinDialog = true
                                    },
                                    onSignOut = { signOut(credentialManager, scope) },
                                    onMessage = { msg, err -> viewModel.emitToast(msg, err) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPinDialog) {
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text(stringResource(R.string.admin_panel)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter your Admin Lock PIN (default: 1234). You can change this PIN anytime inside Admin Settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { pinInput = it },
                        label = { Text(stringResource(R.string.admin_pin_prompt)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_pin_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (viewModel.unlockAdminWithPin(pinInput)) {
                            showPinDialog = false
                        }
                    },
                    modifier = Modifier.testTag("unlock_admin_button")
                ) {
                    Text(stringResource(R.string.unlock_admin))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}
