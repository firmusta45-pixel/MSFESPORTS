package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AdminSecurityConfig
import com.example.data.JoinedMatch
import com.example.data.MsfRepository
import com.example.data.PublicAppConfig
import com.example.data.Tournament
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.WalletTransaction
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ToastEvent(val message: String, val isError: Boolean = false)

@OptIn(ExperimentalCoroutinesApi::class)
class MsfViewModel(
    private val repository: MsfRepository,
    private val currentUserId: String,
    private val initialDisplayName: String = "",
    private val initialPhoneNumber: String = "",
    private val initialGameUid: String = ""
) : ViewModel() {

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _isProfileSynced = MutableStateFlow(false)
    val isProfileSynced: StateFlow<Boolean> = _isProfileSynced.asStateFlow()

    private val _isAdminPanelOpen = MutableStateFlow(false)
    val isAdminPanelOpen: StateFlow<Boolean> = _isAdminPanelOpen.asStateFlow()

    private val _isActionBusy = MutableStateFlow(false)
    val isActionBusy: StateFlow<Boolean> = _isActionBusy.asStateFlow()

    private val _events = MutableSharedFlow<ToastEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    val publicConfig: StateFlow<PublicAppConfig> = repository.observePublicConfig()
        .catch { error ->
            unwrapOrRethrow(error, "publicConfig")
            emit(PublicAppConfig())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), PublicAppConfig())

    val userProfile: StateFlow<UiState<UserProfile?>> = repository.observeUserProfile(currentUserId)
        .toUiStateFlow("userProfile")

    val publicTournaments: StateFlow<UiState<List<Tournament>>> = repository.observePublicTournaments()
        .toUiStateFlow("publicTournaments")

    val joinedMatches: StateFlow<List<JoinedMatch>> = repository.observeJoinedMatches(currentUserId)
        .catch { error ->
            unwrapOrRethrow(error, "joinedMatches")
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val userTransactions: StateFlow<UiState<List<WalletTransaction>>> =
        repository.observeUserTransactions(currentUserId).toUiStateFlow("userTransactions")

    // Admin-gated live streams (only attach snapshot listeners when verified isAdmin == true)
    val adminSecurity: StateFlow<AdminSecurityConfig> = _isAdmin
        .flatMapLatest { admin ->
            if (admin) repository.observeAdminSecurity() else flowOf(AdminSecurityConfig())
        }
        .catch { error ->
            unwrapOrRethrow(error, "adminSecurity")
            emit(AdminSecurityConfig())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), AdminSecurityConfig())

    val adminUsers: StateFlow<UiState<List<UserProfile>>> = _isAdmin
        .flatMapLatest { admin ->
            if (admin) repository.observeAllUsers() else flowOf(emptyList())
        }
        .toUiStateFlow("adminUsers")

    val adminTransactions: StateFlow<UiState<List<WalletTransaction>>> = _isAdmin
        .flatMapLatest { admin ->
            if (admin) repository.observeAllTransactions() else flowOf(emptyList())
        }
        .toUiStateFlow("adminTransactions")

    val adminTournaments: StateFlow<UiState<List<Tournament>>> = _isAdmin
        .flatMapLatest { admin ->
            if (admin) repository.observeAllTournaments() else flowOf(emptyList())
        }
        .toUiStateFlow("adminTournaments")

    init {
        viewModelScope.launch {
            try {
                val firebaseUser = Firebase.auth.currentUser
                if (firebaseUser != null && firebaseUser.uid == currentUserId) {
                    val adminPrivileged = repository.checkAdminPrivilege(firebaseUser)
                    _isAdmin.value = adminPrivileged
                    repository.ensureUserProfileAndSeedIfAdmin(
                        user = firebaseUser,
                        isAdmin = adminPrivileged,
                        initialDisplayName = initialDisplayName,
                        initialPhoneNumber = initialPhoneNumber,
                        initialGameUid = initialGameUid
                    ).onFailure { err ->
                        emitToast(err.localizedMessage ?: "Failed to sync profile.", isError = true)
                    }
                }
            } finally {
                _isProfileSynced.value = true
            }
        }
    }

    private fun <T> Flow<T>.toUiStateFlow(label: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val root = unwrapOrRethrow(error, label)
                emit(UiState.Error(root.message ?: "Failed to load $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    private fun unwrapOrRethrow(error: Throwable, label: String): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing $label", rootError)
        return rootError
    }

    fun emitToast(message: String, isError: Boolean = false) {
        _events.tryEmit(ToastEvent(message, isError))
    }

    fun unlockAdminWithPin(enteredPin: String): Boolean {
        if (!_isAdmin.value) {
            emitToast("Admin access requires an authorized admin Google account.", isError = true)
            return false
        }
        val expectedPin = adminSecurity.value.adminPin.ifBlank { "1234" }
        return if (enteredPin.trim() == expectedPin) {
            _isAdminPanelOpen.value = true
            emitToast("Admin Panel Unlocked")
            true
        } else {
            emitToast("Incorrect Admin PIN", isError = true)
            false
        }
    }

    fun closeAdminPanel() {
        _isAdminPanelOpen.value = false
    }

    // --- Player Actions ---

    fun updateProfile(displayName: String, phoneNumber: String, gameUid: String) {
        runAction("Profile updated!") {
            repository.updatePlayerProfile(displayName, phoneNumber, gameUid)
        }
    }

    fun joinTournament(tournament: Tournament, onLowBalance: () -> Unit) {
        val profile = (userProfile.value as? UiState.Success)?.data
        if (profile == null) {
            emitToast("Loading player profile...", isError = true)
            return
        }
        if (profile.banned) {
            emitToast("Your account is suspended.", isError = true)
            return
        }
        if (profile.walletBalance < tournament.entryFee) {
            emitToast("Insufficient balance! Please deposit ₹${tournament.entryFee - profile.walletBalance} more.", isError = true)
            onLowBalance()
            return
        }
        runAction("Joined ${tournament.title}!") {
            repository.joinTournamentAtomic(profile, tournament)
        }
    }

    fun submitDeposit(amountText: String, utr: String, onSuccess: () -> Unit) {
        val profile = (userProfile.value as? UiState.Success)?.data ?: return
        val amount = amountText.trim().toLongOrNull() ?: 0L
        val minDep = publicConfig.value.minDeposit
        runAction("Deposit request sent! Admin will verify shortly.", onSuccess) {
            repository.submitDepositRequest(profile, amount, utr, minDep)
        }
    }

    fun submitWithdraw(amountText: String, upiId: String, onSuccess: () -> Unit) {
        val profile = (userProfile.value as? UiState.Success)?.data ?: return
        val amount = amountText.trim().toLongOrNull() ?: 0L
        val minWit = publicConfig.value.minWithdraw
        runAction("Withdrawal request submitted!", onSuccess) {
            repository.submitWithdrawRequest(profile, amount, upiId, minWit)
        }
    }

    // --- Admin Actions ---

    fun saveAppSettings(
        appName: String,
        heroTitle: String,
        heroSubtitle: String,
        noticeText: String,
        adminUpiId: String,
        customQrUrl: String,
        supportLink: String,
        minDeposit: Long,
        minWithdraw: Long,
        adminPin: String
    ) {
        viewModelScope.launch {
            _isActionBusy.value = true
            val cfgRes = repository.savePublicConfig(
                appName = appName,
                heroTitle = heroTitle,
                heroSubtitle = heroSubtitle,
                noticeText = noticeText,
                adminUpiId = adminUpiId,
                customQrUrl = customQrUrl,
                supportLink = supportLink,
                minDeposit = minDeposit,
                minWithdraw = minWithdraw
            )
            if (cfgRes.isFailure) {
                emitToast(cfgRes.exceptionOrNull()?.localizedMessage ?: "Failed to save settings.", isError = true)
                _isActionBusy.value = false
                return@launch
            }
            if (adminPin.trim().isNotEmpty()) {
                val pinRes = repository.saveAdminPin(adminPin)
                if (pinRes.isFailure) {
                    emitToast(pinRes.exceptionOrNull()?.localizedMessage ?: "Failed to update Admin PIN.", isError = true)
                    _isActionBusy.value = false
                    return@launch
                }
            }
            _isActionBusy.value = false
            emitToast("All app settings updated live!")
        }
    }

    fun saveTournament(
        existingId: String?,
        game: String,
        title: String,
        matchTime: String,
        prizePool: Long,
        perKill: Long,
        entryFee: Long,
        maxSlots: Long,
        roomId: String,
        roomPassword: String,
        status: String,
        onSuccess: () -> Unit
    ) {
        runAction(if (existingId == null) "Tournament created!" else "Tournament updated!", onSuccess) {
            repository.saveTournament(
                existingId = existingId,
                game = game,
                title = title,
                matchTime = matchTime,
                prizePool = prizePool,
                perKill = perKill,
                entryFee = entryFee,
                maxSlots = maxSlots,
                roomId = roomId,
                roomPassword = roomPassword,
                status = status
            )
        }
    }

    fun deleteTournament(tournamentId: String) {
        runAction("Tournament deleted") {
            repository.deleteTournament(tournamentId)
        }
    }

    fun processDeposit(tx: WalletTransaction, approve: Boolean) {
        val msg = if (approve) "Deposit approved & ₹${tx.amount} credited!" else "Deposit rejected."
        runAction(msg) {
            repository.processDeposit(tx, approve)
        }
    }

    fun processWithdraw(tx: WalletTransaction, approve: Boolean) {
        val msg = if (approve) "Withdrawal marked as paid!" else "Rejected & ₹${tx.amount} refunded to wallet."
        runAction(msg) {
            repository.processWithdraw(tx, approve)
        }
    }

    fun adminUpdateUserBalance(targetUser: UserProfile, newBalance: Long, onSuccess: () -> Unit) {
        runAction("${targetUser.displayName}'s balance set to ₹$newBalance", onSuccess) {
            repository.adminUpdateUserBalance(targetUser, newBalance)
        }
    }

    fun adminToggleBanUser(targetUser: UserProfile) {
        val msg = if (targetUser.banned) "${targetUser.displayName} unbanned." else "${targetUser.displayName} suspended."
        runAction(msg) {
            repository.adminToggleBanUser(targetUser)
        }
    }

    private fun runAction(
        successMessage: String,
        onSuccess: (() -> Unit)? = null,
        block: suspend () -> Result<Unit>
    ) {
        viewModelScope.launch {
            _isActionBusy.value = true
            val result = block()
            _isActionBusy.value = false
            result.onSuccess {
                emitToast(successMessage, isError = false)
                onSuccess?.invoke()
            }.onFailure { err ->
                emitToast(err.localizedMessage ?: "Action failed.", isError = true)
            }
        }
    }

    private companion object {
        const val TAG = "MsfViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
