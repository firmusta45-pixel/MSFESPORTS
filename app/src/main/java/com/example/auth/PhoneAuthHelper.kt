package com.example.auth

import android.content.Context
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

private const val PHONE_AUTH_TAG = "PhoneAuth"

fun startPhoneNumberVerification(
    context: Context,
    phoneNumberE164: String,
    scope: CoroutineScope,
    resendToken: PhoneAuthProvider.ForceResendingToken? = null,
    onCodeSent: (verificationId: String, token: PhoneAuthProvider.ForceResendingToken) -> Unit,
    onAutoVerified: () -> Unit,
    onError: (String) -> Unit
) {
    val activity = context.findActivity() ?: run {
        onError("Unable to start OTP verification without an Activity context.")
        return
    }

    val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
        override fun onVerificationCompleted(credential: PhoneAuthCredential) {
            scope.launch {
                try {
                    Firebase.auth.signInWithCredential(credential).await()
                    onAutoVerified()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(PHONE_AUTH_TAG, "Auto phone sign-in failed", e)
                    onError(friendlyPhoneAuthError(e))
                }
            }
        }

        override fun onVerificationFailed(e: FirebaseException) {
            Log.e(PHONE_AUTH_TAG, "Phone verification failed", e)
            onError(friendlyPhoneAuthError(e))
        }

        override fun onCodeSent(
            verificationId: String,
            token: PhoneAuthProvider.ForceResendingToken
        ) {
            onCodeSent(verificationId, token)
        }
    }

    val builder = PhoneAuthOptions.newBuilder(Firebase.auth)
        .setPhoneNumber(phoneNumberE164)
        .setTimeout(60L, TimeUnit.SECONDS)
        .setActivity(activity)
        .setCallbacks(callbacks)

    if (resendToken != null) {
        builder.setForceResendingToken(resendToken)
    }

    PhoneAuthProvider.verifyPhoneNumber(builder.build())
}

fun verifyPhoneOtpCode(
    verificationId: String,
    otpCode: String,
    scope: CoroutineScope,
    onSuccess: () -> Unit,
    onError: (String) -> Unit
) {
    val cleanCode = otpCode.trim()
    if (cleanCode.length != 6) {
        onError("Please enter the 6-digit OTP.")
        return
    }
    scope.launch {
        try {
            val credential = PhoneAuthProvider.getCredential(verificationId, cleanCode)
            Firebase.auth.signInWithCredential(credential).await()
            onSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(PHONE_AUTH_TAG, "OTP verification failed", e)
            onError(friendlyPhoneAuthError(e))
        }
    }
}

private fun friendlyPhoneAuthError(e: Exception): String {
    val authErr = e as? FirebaseAuthException
    val code = authErr?.errorCode.orEmpty()
    val rawMsg = e.localizedMessage.orEmpty()
    return when {
        code == "ERROR_OPERATION_NOT_ALLOWED" || rawMsg.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) ->
            "Phone OTP is not enabled yet in Firebase Console. Enable Authentication > Sign-in method > Phone for project gen-lang-client-0931292166."
        code == "ERROR_INVALID_VERIFICATION_CODE" ->
            "Invalid OTP code. Please check the 6-digit SMS code and try again."
        code == "ERROR_SESSION_EXPIRED" ->
            "OTP expired. Please tap Resend OTP."
        code == "ERROR_TOO_MANY_REQUESTS" || rawMsg.contains("TOO_MANY_REQUESTS", ignoreCase = true) ->
            "Too many OTP requests. Please wait a bit before trying again."
        code == "ERROR_BILLING_NOT_ENABLED" || rawMsg.contains("BILLING_NOT_ENABLED", ignoreCase = true) ->
            "Firebase Phone SMS requires billing or a Firebase Console test phone number for this project."
        else -> rawMsg.ifBlank { "Phone verification failed. Please try again." }
    }
}
