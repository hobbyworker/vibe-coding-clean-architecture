package com.example.todo.app

import android.Manifest.permission.ACCESS_LOCAL_NETWORK
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * Asks for the local network permission when the app first opens, and returns whether the question is settled: there
 * is nothing to ask, or the user answered. Until then a sync cannot reach a server on the local network, and one
 * that starts would still be failing when the user allows it.
 */
@Composable
fun localNetworkPermissionSettled(): Boolean {
    val activity = checkNotNull(LocalActivity.current)
    var settled by rememberSaveable { mutableStateOf(!activity.shouldAskForLocalNetwork()) }
    // Saved, so that turning the device while the question is open does not ask a second time.
    var asked by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(RequestPermission()) { settled = true }
    LaunchedEffect(Unit) {
        if (!settled && !asked) {
            asked = true
            request.launch(ACCESS_LOCAL_NETWORK)
        }
    }
    return settled
}

/** Android remembers a refusal: from then on it says that a rationale should be shown. */
private fun Activity.shouldAskForLocalNetwork(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN &&
        checkSelfPermission(ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED &&
        !shouldShowRequestPermissionRationale(ACCESS_LOCAL_NETWORK)
