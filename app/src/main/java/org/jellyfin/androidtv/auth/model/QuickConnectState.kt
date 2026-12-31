package org.jellyfin.androidtv.auth.model

import java.time.Instant

sealed class QuickConnectState

/**
 * State unknown until first poll completed.
 */
data object UnknownQuickConnectState : QuickConnectState()

/**
 * Server does not have QuickConnect enabled.
 */
data object UnavailableQuickConnectState : QuickConnectState()

/**
 * Server does not answer. It will be asked again.
 */
data object UnreachableQuickConnectState : QuickConnectState()

/**
 * Connection is pending.
 */
data class PendingQuickConnectState(val code: String, val expiresAt: Instant) : QuickConnectState()

/**
 * User connected.
 */
data object ConnectedQuickConnectState : QuickConnectState()
