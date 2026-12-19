package com.saporini.mobile_desktop.core.session

import kotlinx.coroutines.launch
import com.saporini.mobile_desktop.auth.data.dto.CurrentUserResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The restaurant (and branch) the Super Admin or a Co-Super-Admin entered from the restaurant list. */
data class ActingRestaurant(
    val restaurantId: String,
    val restaurantName: String,
    val branchId: String? = null,
    val branchName: String? = null,
    val branchCount: Int = 1
)

/**
 * Another branch of their own restaurant an owner, co-owner or admin is working in (user, 2026-11-23: each workspace at
 * branch level or for the whole restaurant). MOCK until the server takes it as the branch they act in: path-based calls
 * follow it already (any branch of one's restaurant is open to them), the few that use the person's default branch don't.
 */
data class WorkingBranch(val restaurantId: String, val branchId: String, val branchName: String)

/** The Super Admin and Co-Super-Admins belong to no restaurant; they work inside the one they enter. */
fun isPlatformAdmin(user: CurrentUserResponse?): Boolean =
    user?.roles.orEmpty().any { it.equals("SUPER_ADMIN", ignoreCase = true) || it.equals("CO_SUPER_ADMIN", ignoreCase = true) }

fun isSuperAdmin(user: CurrentUserResponse?): Boolean = user?.roles.orEmpty().any { it.equals("SUPER_ADMIN", ignoreCase = true) }

class SessionManager {
    private var userLoader: (suspend () -> CurrentUserResponse)? = null
    private var identityRevision = 0L
    private val refreshLock = kotlinx.coroutines.sync.Mutex()

    fun setUserLoader(loader: suspend () -> CurrentUserResponse) { userLoader = loader }

    // Tells the server this device signs out (everywhere = every device of the person); set by the HTTP client.
    // [reason] LOCKED / IDLE (a till locked) only changes the restaurant's audit line.
    private var serverSignOut: (suspend (refreshToken: String, everywhere: Boolean, reason: String?) -> Unit)? = null
    fun setServerSignOut(call: suspend (refreshToken: String, everywhere: Boolean, reason: String?) -> Unit) { serverSignOut = call }
    private val background = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    private val _signedOutReason = MutableStateFlow<String?>(null)

    /**
     * Why the server ended this sign-in (user, 2026-11-18: show the Signed out screen with the reason): a session revocation
     * reason (PASSWORD_CHANGED, LOGOUT_ALL, SESSION_LIMIT, EXPIRED…); null when it didn't say, when the person signed out
     * themselves or is signed in (then the sign-in form shows).
     */
    val signedOutReason: StateFlow<String?> = _signedOutReason.asStateFlow()
    fun clearSignedOutReason() { _signedOutReason.value = null }

    suspend fun refreshPermissions() {
        val loader = userLoader ?: return
        refreshLock.lock()
        try {
            val before = signedIn.value ?: return
            val revision = identityRevision
            try {
                val fresh = loader()
                if (revision == identityRevision && signedIn.value?.id == before.id && fresh.id == before.id) signIn(fresh)
            } catch (e: com.saporini.mobile_desktop.core.network.ApiException) {
                if (e.status == 401 && revision == identityRevision) endedByServer(e.reason)
                throw e
            }
        } finally { refreshLock.unlock() }
    }

    // The person as the server knows them.
    private val signedIn = MutableStateFlow<CurrentUserResponse?>(null)

    private val _actingRestaurant = MutableStateFlow<ActingRestaurant?>(null)
    val actingRestaurant: StateFlow<ActingRestaurant?> = _actingRestaurant.asStateFlow()

    private val _workingBranch = MutableStateFlow<WorkingBranch?>(null)
    val workingBranch: StateFlow<WorkingBranch?> = _workingBranch.asStateFlow()

    /** The branch the person belongs to (their default one); for a super admin the one they entered. */
    val homeBranchId: String? get() = signedIn.value?.let { if (isPlatformAdmin(it)) _actingRestaurant.value?.branchId else it.defaultBranchId }

    /**
     * Work in another branch of the same restaurant (the switcher in every workspace's bar): a super admin switches the
     * branch they entered; anyone else gets it as their working branch until they pick their own again or sign out.
     */
    fun workIn(branchId: String, branchName: String) {
        val user = signedIn.value ?: return
        if (isPlatformAdmin(user)) { switchBranch(branchId, branchName); return }
        val restaurantId = user.restaurantId ?: return
        _workingBranch.value = if (branchId == user.defaultBranchId) null else WorkingBranch(restaurantId, branchId, branchName)
        publish()
    }
    private val _contextError = MutableStateFlow<String?>(null)
    val contextError: StateFlow<String?> = _contextError.asStateFlow()
    fun clearContextError() { _contextError.value = null }

    /** An old request must never eject a newly chosen branch. */
    fun rejectRestaurantContext(restaurantId: String?, branchId: String?, message: String) {
        val current = _actingRestaurant.value ?: return
        if (current.restaurantId != restaurantId || current.branchId != branchId) return
        _contextError.value = message
        leaveRestaurant()
    }

    /**
     * The person as every screen sees them. For a super admin, the restaurant and branch are the ones they entered
     * (none on the restaurant list), so the POS, Admin Hub, KDS, Statistics and Fraud Detection work for that
     * restaurant without knowing about super admins.
     */
    private val _currentUser = MutableStateFlow<CurrentUserResponse?>(null)
    val currentUser: StateFlow<CurrentUserResponse?> = _currentUser.asStateFlow()

    private val _isAuthenticated = MutableStateFlow(false)

    val isAuthenticated: StateFlow<Boolean> = _isAuthenticated.asStateFlow()

    fun signIn(fresh: CurrentUserResponse) {
        // The server lists the same permissions in another order after a token refresh than from /auth/me. Sorted, the
        // same person with the same rights is the same value, so screens aren't reset every 15 minutes (2026-11-24).
        val user = fresh.copy(permissions = fresh.permissions.distinct().sorted())
        val previous = signedIn.value
        if (previous?.id != user.id) identityRevision++
        signedIn.value = user
        // A fresh sign-in as someone else (or without super admin rights) starts outside any restaurant.
        if (previous?.id != user.id || !isPlatformAdmin(user)) _actingRestaurant.value = null
        if (previous?.id != user.id) _workingBranch.value = null
        if (isPlatformAdmin(user) && "RESTAURANTS_READ" !in user.permissions && _actingRestaurant.value != null) {
            _contextError.value = "Your restaurant access changed. Choose a restaurant again when access is restored."
            _actingRestaurant.value = null
        }
        publish()
        _isAuthenticated.value = true
    }

    /** Super admins only: work inside this restaurant and branch from now on. */
    fun enterRestaurant(restaurant: ActingRestaurant) {
        if (!isPlatformAdmin(signedIn.value) || signedIn.value?.isActive != true || "RESTAURANTS_READ" !in signedIn.value!!.permissions) return
        _contextError.value = null
        _actingRestaurant.value = restaurant
        publish()
    }

    /** Super admins only: switch branch inside the entered restaurant. */
    fun switchBranch(branchId: String, branchName: String) {
        val current = _actingRestaurant.value ?: return
        _actingRestaurant.value = current.copy(branchId = branchId, branchName = branchName)
        publish()
    }

    /** Keeps the shown name up to date after it was changed in the Restaurant app. */
    fun renameActingRestaurant(restaurantId: String, name: String) {
        val current = _actingRestaurant.value ?: return
        if (current.restaurantId != restaurantId || current.restaurantName == name) return
        _actingRestaurant.value = current.copy(restaurantName = name)
    }

    /** Back to the restaurant list. */
    fun leaveRestaurant() {
        _actingRestaurant.value = null
        publish()
    }

    /**
     * The person signs out: the device forgets the sign-in at once, and the server is told behind it (so the session ends
     * there too and stops counting toward the device limit; user, 2026-11-18). No answer from the server changes nothing here.
     */
    fun signOut(reason: String? = null) {
        val refreshToken = TokenStore.refreshToken.value
        _signedOutReason.value = null
        endLocally()
        val call = serverSignOut
        if (refreshToken != null && call != null) background.launch {
            kotlinx.coroutines.withTimeoutOrNull(8_000) { runCatching { call(refreshToken, false, reason) } }
        }
    }

    /**
     * "Sign out everywhere": the server signs the person out on every device, this one too, then this device forgets the
     * sign-in. Throws when the server couldn't be reached, so the person knows the other devices are still signed in.
     */
    suspend fun signOutEverywhere() {
        val refreshToken = TokenStore.refreshToken.value
        val call = serverSignOut
        if (refreshToken != null && call != null) call(refreshToken, true, null)
        _signedOutReason.value = null
        endLocally()
    }

    /**
     * The server ended this sign-in (refresh refused): the app shows Signed out with [reason]. Without a reason there is
     * nothing to explain, so it goes straight to the sign-in form (user, 2026-11-30: "it should just send me to the login,
     * why does it say sign in again?").
     */
    fun endedByServer(reason: String?) {
        if (signedIn.value == null && TokenStore.refreshToken.value == null) return
        _signedOutReason.value = reason
        endLocally()
    }

    private fun endLocally() {
        identityRevision++
        signedIn.value = null
        _actingRestaurant.value = null
        _workingBranch.value = null
        _contextError.value = null
        _currentUser.value = null
        _isAuthenticated.value = false
        TokenStore.clear()
    }

    private fun publish() {
        val user = signedIn.value
        val acting = _actingRestaurant.value
        _currentUser.value = when {
            user == null -> null
            !isPlatformAdmin(user) -> _workingBranch.value?.takeIf { it.restaurantId == user.restaurantId }
                ?.let { user.copy(defaultBranchId = it.branchId) } ?: user
            else -> user.copy(restaurantId = acting?.restaurantId, defaultBranchId = acting?.branchId)
        }
    }
}
