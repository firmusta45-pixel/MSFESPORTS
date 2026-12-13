package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class MsfRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    companion object {
        const val BOOTSTRAP_ADMIN_EMAIL = "msfgamer34@gmail.com"
    }

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        }
        return uid
    }

    suspend fun checkAdminPrivilege(user: FirebaseUser): Boolean {
        val emailMatch = user.email.equals(BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true) && user.isEmailVerified
        if (emailMatch) return true
        val path = "admins/${user.uid}"
        return try {
            val snap = db.collection("admins").document(user.uid).get().await()
            snap.exists()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            false
        }
    }

    suspend fun ensureUserProfileAndSeedIfAdmin(
        user: FirebaseUser,
        isAdmin: Boolean,
        initialDisplayName: String = "",
        initialPhoneNumber: String = "",
        initialGameUid: String = ""
    ): Result<Unit> {
        val uid = user.uid
        val userPath = "users/$uid"
        return try {
            val userRef = db.collection("users").document(uid)
            val userSnap = userRef.get().await()
            val cleanPhone = (user.phoneNumber?.trim().takeIf { !it.isNullOrBlank() } ?: initialPhoneNumber.trim()).take(20)
            val cleanInitialUid = initialGameUid.trim().take(40)
            val cleanInitialName = initialDisplayName.trim().take(60)

            if (!userSnap.exists()) {
                val safeName = cleanInitialName
                    .ifBlank { user.displayName?.trim().orEmpty() }
                    .ifBlank { "MSF Player" }
                    .take(60)
                val safeEmail = (user.email ?: "").take(120)
                val defaultGameUid = cleanInitialUid.ifBlank { "MSF_${uid.take(6).uppercase()}" }
                userRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "email" to safeEmail,
                        "phoneNumber" to cleanPhone,
                        "gameUid" to defaultGameUid,
                        "walletBalance" to 0L,
                        "banned" to false,
                        "joinedCount" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val existingPhone = userSnap.getString("phoneNumber").orEmpty()
                val existingBanned = userSnap.getBoolean("banned") ?: false
                if (!existingBanned && cleanPhone.isNotBlank() && existingPhone.isBlank()) {
                    val updates = mutableMapOf<String, Any>(
                        "phoneNumber" to cleanPhone,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (cleanInitialUid.isNotBlank()) {
                        updates["gameUid"] = cleanInitialUid
                    }
                    if (cleanInitialName.isNotBlank()) {
                        updates["displayName"] = cleanInitialName
                    }
                    userRef.update(updates).await()
                }
            }

            if (isAdmin) {
                seedInitialDataIfMissing()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userPath)
            Result.failure(e)
        }
    }

    private suspend fun seedInitialDataIfMissing() {
        val publicCfgRef = db.collection("app_config").document("public")
        val publicSnap = publicCfgRef.get().await()
        if (!publicSnap.exists()) {
            publicCfgRef.set(
                mapOf(
                    "appName" to "MSF",
                    "heroTitle" to "MSF Esports Arena",
                    "heroSubtitle" to "Play daily BGMI, Free Fire & Ludo tournaments. Scan UPI QR to deposit & win cash prizes!",
                    "noticeText" to "Welcome to MSF! Scan UPI QR for fast deposits & quick withdrawals 24x7.",
                    "adminUpiId" to "msftournaments@upi",
                    "customQrUrl" to "",
                    "supportLink" to "https://wa.me/919999999999",
                    "minDeposit" to 10L,
                    "minWithdraw" to 50L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }

        val secCfgRef = db.collection("app_config").document("admin_security")
        val secSnap = secCfgRef.get().await()
        if (!secSnap.exists()) {
            secCfgRef.set(
                mapOf(
                    "adminPin" to "1234",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }

        val existingTourns = db.collection("tournaments")
            .whereEqualTo("visibility", "public")
            .limit(1)
            .get()
            .await()
        if (existingTourns.isEmpty) {
            val batch = db.batch()
            val starters = listOf(
                mapOf(
                    "game" to "BGMI",
                    "title" to "Erangel Squad Rush #101",
                    "matchTime" to "Today, 8:00 PM",
                    "prizePool" to 2000L,
                    "perKill" to 25L,
                    "entryFee" to 50L,
                    "filledSlots" to 0L,
                    "maxSlots" to 48L,
                    "roomId" to "",
                    "roomPassword" to "",
                    "status" to "open",
                    "visibility" to "public",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                mapOf(
                    "game" to "Free Fire",
                    "title" to "Bermuda Solo Headshot Cup",
                    "matchTime" to "Today, 9:30 PM",
                    "prizePool" to 1000L,
                    "perKill" to 15L,
                    "entryFee" to 30L,
                    "filledSlots" to 0L,
                    "maxSlots" to 40L,
                    "roomId" to "",
                    "roomPassword" to "",
                    "status" to "open",
                    "visibility" to "public",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                mapOf(
                    "game" to "Ludo",
                    "title" to "Classic 1v1 Cash Battle",
                    "matchTime" to "Live Now",
                    "prizePool" to 180L,
                    "perKill" to 0L,
                    "entryFee" to 100L,
                    "filledSlots" to 0L,
                    "maxSlots" to 2L,
                    "roomId" to "",
                    "roomPassword" to "",
                    "status" to "open",
                    "visibility" to "public",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            starters.forEach { payload ->
                val docRef = db.collection("tournaments").document()
                batch.set(docRef, payload)
            }
            batch.commit().await()
        }
    }

    // --- Real-Time Observation Streams ---

    fun observePublicConfig(): Flow<PublicAppConfig> = flow {
        val uid = requireUserId()
        val path = "app_config/public"
        emitAll(
            db.collection("app_config").document("public")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(PublicAppConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: PublicAppConfig()
                    } else {
                        PublicAppConfig()
                    }
                }
                .catch { error ->
                    logStreamErrorIfSignedIn(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeAdminSecurity(): Flow<AdminSecurityConfig> = flow {
        val uid = requireUserId()
        val path = "app_config/admin_security"
        emitAll(
            db.collection("app_config").document("admin_security")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(AdminSecurityConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: AdminSecurityConfig()
                    } else {
                        AdminSecurityConfig()
                    }
                }
                .catch { error ->
                    logStreamErrorIfSignedIn(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    logStreamErrorIfSignedIn(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeJoinedMatches(userId: String): Flow<List<JoinedMatch>> = flow {
        val uid = requireUserId()
        val path = "users/$userId/joined_matches"
        emitAll(
            db.collection("users").document(userId).collection("joined_matches")
                .snapshots()
                .map { snap ->
                    snap.toObjects(JoinedMatch::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.joinedAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observePublicTournaments(): Flow<List<Tournament>> = flow {
        val uid = requireUserId()
        val path = "tournaments"
        emitAll(
            db.collection("tournaments")
                .whereEqualTo("visibility", "public")
                .snapshots()
                .map { snap ->
                    snap.toObjects(Tournament::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeUserTransactions(userId: String): Flow<List<WalletTransaction>> = flow {
        val uid = requireUserId()
        val path = "transactions"
        emitAll(
            db.collection("transactions")
                .whereEqualTo("userId", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(WalletTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    // Admin-only streams
    fun observeAllUsers(): Flow<List<UserProfile>> = flow {
        val uid = requireUserId()
        val path = "users"
        emitAll(
            db.collection("users")
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeAllTransactions(): Flow<List<WalletTransaction>> = flow {
        val uid = requireUserId()
        val path = "transactions"
        emitAll(
            db.collection("transactions")
                .snapshots()
                .map { snap ->
                    snap.toObjects(WalletTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeAllTournaments(): Flow<List<Tournament>> = flow {
        val uid = requireUserId()
        val path = "tournaments"
        emitAll(
            db.collection("tournaments")
                .snapshots()
                .map { snap ->
                    snap.toObjects(Tournament::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfSignedIn(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    private fun logStreamErrorIfSignedIn(
        error: Throwable,
        operationType: OperationType,
        path: String,
        uid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    // --- Player Actions ---

    suspend fun updatePlayerProfile(
        displayName: String,
        phoneNumber: String,
        gameUid: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val cleanName = displayName.trim().take(60)
            val cleanPhone = phoneNumber.trim().take(20)
            val cleanUid = gameUid.trim().take(40)
            require(cleanName.isNotEmpty()) { "Player name cannot be empty." }
            val digitsOnly = cleanPhone.filter { it.isDigit() }
            require(digitsOnly.length >= 10) { "Please enter a valid 10-digit mobile number." }
            db.collection("users").document(uid).update(
                mapOf(
                    "displayName" to cleanName,
                    "phoneNumber" to cleanPhone,
                    "gameUid" to cleanUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinTournamentAtomic(user: UserProfile, tournament: Tournament): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "tournaments/${tournament.id}/entries/$uid"
        return try {
            require(uid == user.userId) { "Session mismatch." }
            require(!user.banned) { "Account is suspended." }
            require(tournament.id.isNotBlank()) { "Invalid match ID." }
            require(tournament.status == "open") { "This tournament is no longer open." }
            require(tournament.filledSlots < tournament.maxSlots) { "Match is already full." }
            require(user.walletBalance >= tournament.entryFee) { "Insufficient wallet balance! Deposit first." }

            val entryRef = db.collection("tournaments").document(tournament.id)
                .collection("entries").document(uid)
            val alreadyJoined = entryRef.get().await().exists()
            if (alreadyJoined) {
                return Result.failure(IllegalStateException("You have already joined this match."))
            }

            val batch = db.batch()
            val userRef = db.collection("users").document(uid)
            val tournRef = db.collection("tournaments").document(tournament.id)
            val joinedRef = userRef.collection("joined_matches").document(tournament.id)
            val txRef = db.collection("transactions").document()

            batch.update(
                userRef,
                mapOf(
                    "walletBalance" to (user.walletBalance - tournament.entryFee),
                    "joinedCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                tournRef,
                mapOf(
                    "filledSlots" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                entryRef,
                mapOf(
                    "userId" to uid,
                    "displayName" to user.displayName.take(60),
                    "gameUid" to user.gameUid.take(40),
                    "joinedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                joinedRef,
                mapOf(
                    "tournamentId" to tournament.id,
                    "gameUid" to user.gameUid.take(40),
                    "entryFee" to tournament.entryFee,
                    "joinedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                txRef,
                mapOf(
                    "userId" to uid,
                    "userName" to user.displayName.take(60),
                    "userEmail" to user.email.ifBlank { user.phoneNumber }.take(120),
                    "type" to "entry",
                    "amount" to tournament.entryFee,
                    "detail" to "Joined: ${tournament.title}".take(160),
                    "status" to "approved",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun submitDepositRequest(
        user: UserProfile,
        amount: Long,
        utr: String,
        minDeposit: Long
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "transactions"
        return try {
            require(uid == user.userId) { "Session mismatch." }
            require(!user.banned) { "Account is suspended." }
            require(amount >= minDeposit && amount <= 10_000_000L) { "Minimum deposit is ₹$minDeposit." }
            val cleanUtr = utr.trim()
            require(cleanUtr.length >= 6) { "Enter a valid UTR / Transaction Reference ID (min 6 chars)." }

            val txRef = db.collection("transactions").document()
            txRef.set(
                mapOf(
                    "userId" to uid,
                    "userName" to user.displayName.take(60),
                    "userEmail" to user.email.ifBlank { user.phoneNumber }.take(120),
                    "type" to "deposit",
                    "amount" to amount,
                    "detail" to "UTR: $cleanUtr".take(160),
                    "status" to "pending",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun submitWithdrawRequest(
        user: UserProfile,
        amount: Long,
        upiId: String,
        minWithdraw: Long
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "transactions"
        return try {
            require(uid == user.userId) { "Session mismatch." }
            require(!user.banned) { "Account is suspended." }
            require(amount >= minWithdraw && amount <= 10_000_000L) { "Minimum withdrawal is ₹$minWithdraw." }
            require(amount <= user.walletBalance) { "Insufficient wallet balance." }
            val cleanUpi = upiId.trim()
            require(cleanUpi.contains("@") && cleanUpi.length >= 5) { "Enter a valid UPI ID (e.g. name@okaxis)." }

            val batch = db.batch()
            val userRef = db.collection("users").document(uid)
            val txRef = db.collection("transactions").document()

            batch.update(
                userRef,
                mapOf(
                    "walletBalance" to (user.walletBalance - amount),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                txRef,
                mapOf(
                    "userId" to uid,
                    "userName" to user.displayName.take(60),
                    "userEmail" to user.email.ifBlank { user.phoneNumber }.take(120),
                    "type" to "withdraw",
                    "amount" to amount,
                    "detail" to "UPI: $cleanUpi".take(160),
                    "status" to "pending",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- Admin Actions ---

    suspend fun savePublicConfig(
        appName: String,
        heroTitle: String,
        heroSubtitle: String,
        noticeText: String,
        adminUpiId: String,
        customQrUrl: String,
        supportLink: String,
        minDeposit: Long,
        minWithdraw: Long
    ): Result<Unit> {
        val path = "app_config/public"
        return try {
            requireUserId()
            val cleanAppName = appName.trim().take(30)
            val cleanHeroTitle = heroTitle.trim().take(80)
            require(cleanAppName.isNotEmpty()) { "App name cannot be empty." }
            require(cleanHeroTitle.isNotEmpty()) { "Hero title cannot be empty." }
            require(minDeposit in 1L..100_000L) { "Min deposit must be between ₹1 and ₹1,00,000." }
            require(minWithdraw in 1L..100_000L) { "Min withdraw must be between ₹1 and ₹1,00,000." }

            db.collection("app_config").document("public").set(
                mapOf(
                    "appName" to cleanAppName,
                    "heroTitle" to cleanHeroTitle,
                    "heroSubtitle" to heroSubtitle.trim().take(240),
                    "noticeText" to noticeText.trim().take(300),
                    "adminUpiId" to adminUpiId.trim().take(100),
                    "customQrUrl" to customQrUrl.trim().take(500),
                    "supportLink" to supportLink.trim().take(500),
                    "minDeposit" to minDeposit,
                    "minWithdraw" to minWithdraw,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveAdminPin(newPin: String): Result<Unit> {
        val path = "app_config/admin_security"
        return try {
            requireUserId()
            val cleanPin = newPin.trim()
            require(cleanPin.length in 4..12) { "Admin PIN must be 4 to 12 characters." }
            db.collection("app_config").document("admin_security").set(
                mapOf(
                    "adminPin" to cleanPin,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveTournament(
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
        status: String
    ): Result<Unit> {
        val path = if (existingId.isNullOrBlank()) "tournaments" else "tournaments/$existingId"
        return try {
            requireUserId()
            val cleanGame = game.trim().take(40)
            val cleanTitle = title.trim().take(80)
            val cleanTime = matchTime.trim().take(60)
            require(cleanGame.isNotEmpty()) { "Game name is required." }
            require(cleanTitle.isNotEmpty()) { "Match title is required." }
            require(cleanTime.isNotEmpty()) { "Match time is required." }
            require(prizePool in 0L..10_000_000L) { "Prize pool must be >= 0." }
            require(perKill in 0L..100_000L) { "Per kill must be >= 0." }
            require(entryFee in 0L..100_000L) { "Entry fee must be >= 0." }
            require(maxSlots in 2L..1000L) { "Max slots must be between 2 and 1000." }
            val safeStatus = TournamentStatus.fromRaw(status).raw

            if (existingId.isNullOrBlank()) {
                val docRef = db.collection("tournaments").document()
                docRef.set(
                    mapOf(
                        "game" to cleanGame,
                        "title" to cleanTitle,
                        "matchTime" to cleanTime,
                        "prizePool" to prizePool,
                        "perKill" to perKill,
                        "entryFee" to entryFee,
                        "filledSlots" to 0L,
                        "maxSlots" to maxSlots,
                        "roomId" to roomId.trim().take(60),
                        "roomPassword" to roomPassword.trim().take(60),
                        "status" to safeStatus,
                        "visibility" to "public",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                db.collection("tournaments").document(existingId).update(
                    mapOf(
                        "game" to cleanGame,
                        "title" to cleanTitle,
                        "matchTime" to cleanTime,
                        "prizePool" to prizePool,
                        "perKill" to perKill,
                        "entryFee" to entryFee,
                        "maxSlots" to maxSlots,
                        "roomId" to roomId.trim().take(60),
                        "roomPassword" to roomPassword.trim().take(60),
                        "status" to safeStatus,
                        "visibility" to "public",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTournament(tournamentId: String): Result<Unit> {
        val path = "tournaments/$tournamentId"
        return try {
            requireUserId()
            require(tournamentId.isNotBlank()) { "Invalid tournament ID." }
            db.collection("tournaments").document(tournamentId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun processDeposit(tx: WalletTransaction, approve: Boolean): Result<Unit> {
        val path = "transactions/${tx.id}"
        return try {
            requireUserId()
            require(tx.id.isNotBlank() && tx.status == "pending") { "Transaction already processed." }
            val batch = db.batch()
            val txRef = db.collection("transactions").document(tx.id)
            batch.update(
                txRef,
                mapOf(
                    "status" to if (approve) "approved" else "rejected",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (approve) {
                val userRef = db.collection("users").document(tx.userId)
                batch.update(
                    userRef,
                    mapOf(
                        "walletBalance" to FieldValue.increment(tx.amount),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun processWithdraw(tx: WalletTransaction, approve: Boolean): Result<Unit> {
        val path = "transactions/${tx.id}"
        return try {
            requireUserId()
            require(tx.id.isNotBlank() && tx.status == "pending") { "Transaction already processed." }
            val batch = db.batch()
            val txRef = db.collection("transactions").document(tx.id)
            batch.update(
                txRef,
                mapOf(
                    "status" to if (approve) "approved" else "rejected",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (!approve) {
                // Refund rejected withdrawal back to user's wallet
                val userRef = db.collection("users").document(tx.userId)
                batch.update(
                    userRef,
                    mapOf(
                        "walletBalance" to FieldValue.increment(tx.amount),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminUpdateUserBalance(targetUser: UserProfile, newBalance: Long): Result<Unit> {
        val path = "users/${targetUser.userId}"
        return try {
            requireUserId()
            require(newBalance in 0L..10_000_000L) { "Balance must be between ₹0 and ₹1,00,00,000." }
            val batch = db.batch()
            val userRef = db.collection("users").document(targetUser.userId)
            batch.update(
                userRef,
                mapOf(
                    "walletBalance" to newBalance,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val diff = kotlin.math.abs(newBalance - targetUser.walletBalance).coerceAtLeast(1L)
            val txRef = db.collection("transactions").document()
            batch.set(
                txRef,
                mapOf(
                    "userId" to targetUser.userId,
                    "userName" to targetUser.displayName.take(60),
                    "userEmail" to targetUser.email.ifBlank { targetUser.phoneNumber }.take(120),
                    "type" to "admin_adjust",
                    "amount" to diff,
                    "detail" to "Admin set balance to ₹$newBalance".take(160),
                    "status" to "approved",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminToggleBanUser(targetUser: UserProfile): Result<Unit> {
        val path = "users/${targetUser.userId}"
        return try {
            requireUserId()
            db.collection("users").document(targetUser.userId).update(
                mapOf(
                    "banned" to !targetUser.banned,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
