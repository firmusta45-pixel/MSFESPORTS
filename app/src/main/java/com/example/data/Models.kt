package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class PublicAppConfig(
    @DocumentId val id: String = "public",
    val appName: String = "MSF",
    val heroTitle: String = "MSF Esports Arena",
    val heroSubtitle: String = "Join daily BGMI, Free Fire & Ludo matches. Scan QR to deposit & win cash prizes!",
    val noticeText: String = "Welcome to MSF! Scan UPI QR for fast deposits & quick withdrawals 24x7.",
    val adminUpiId: String = "msftournaments@upi",
    val customQrUrl: String = "",
    val supportLink: String = "https://wa.me/919999999999",
    val minDeposit: Long = 10L,
    val minWithdraw: Long = 50L,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdminSecurityConfig(
    @DocumentId val id: String = "admin_security",
    val adminPin: String = "1234",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Player",
    val email: String = "",
    val phoneNumber: String = "",
    val gameUid: String = "",
    val walletBalance: Long = 0L,
    val banned: Boolean = false,
    val joinedCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class JoinedMatch(
    @DocumentId val id: String = "",
    val tournamentId: String = "",
    val gameUid: String = "",
    val entryFee: Long = 0L,
    @ServerTimestamp val joinedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Tournament(
    @DocumentId val id: String = "",
    val game: String = "BGMI",
    val title: String = "",
    val matchTime: String = "",
    val prizePool: Long = 0L,
    val perKill: Long = 0L,
    val entryFee: Long = 0L,
    val filledSlots: Long = 0L,
    val maxSlots: Long = 48L,
    val roomId: String = "",
    val roomPassword: String = "",
    val status: String = "open",
    val visibility: String = "public",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WalletTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val userEmail: String = "",
    val type: String = "deposit",
    val amount: Long = 0L,
    val detail: String = "",
    val status: String = "pending",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class TournamentStatus(val raw: String, val label: String) {
    OPEN("open", "Open"),
    LIVE("live", "Live"),
    COMPLETED("completed", "Completed");

    companion object {
        fun fromRaw(raw: String): TournamentStatus =
            entries.firstOrNull { it.raw == raw } ?: OPEN
    }
}

enum class TransactionType(val raw: String, val label: String) {
    DEPOSIT("deposit", "Deposit"),
    WITHDRAW("withdraw", "Withdraw"),
    ENTRY("entry", "Match Entry"),
    ADMIN_ADJUST("admin_adjust", "Admin Adjustment");

    companion object {
        fun fromRaw(raw: String): TransactionType =
            entries.firstOrNull { it.raw == raw } ?: DEPOSIT
    }
}

enum class TransactionStatus(val raw: String, val label: String) {
    PENDING("pending", "Pending"),
    APPROVED("approved", "Approved"),
    REJECTED("rejected", "Rejected");

    companion object {
        fun fromRaw(raw: String): TransactionStatus =
            entries.firstOrNull { it.raw == raw } ?: PENDING
    }
}
