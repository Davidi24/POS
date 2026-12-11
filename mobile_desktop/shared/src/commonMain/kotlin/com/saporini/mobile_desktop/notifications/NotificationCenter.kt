package com.saporini.mobile_desktop.notifications

import com.saporini.mobile_desktop.core.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StaffNotification(
    val id: String,
    val eventCode: String,
    val title: String,
    val message: String,
    val referenceType: String?,
    val referenceId: String?,
    val createdAt: String?,
    val read: Boolean,
    val markReadAllowed: Boolean = true,
    val personName: String? = null,
    val tableLabel: String? = null,
    val floor: Boolean = false,
    val urgent: Boolean = false,
    val restaurantId: String? = null
) {
    val canMarkRead: Boolean get() = !read && markReadAllowed
}

data class NotificationsState(
    val items: List<StaffNotification> = emptyList(),
    val unreadCount: Int = 0,
    val loading: Boolean = false,
    val available: Boolean = false
)

// One shared inbox for the signed-in user: loads the latest notifications and follows the live stream.
class NotificationCenter(
    private val api: NotificationApi,
    private val sessionManager: SessionManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow(NotificationsState())
    val state: StateFlow<NotificationsState> = _state.asStateFlow()

    // Fires for notifications that arrived while the app was open (for a small pop-up).
    private val _arrivals = MutableSharedFlow<StaffNotification>(extraBufferCapacity = 8)
    val arrivals: SharedFlow<StaffNotification> = _arrivals.asSharedFlow()

    // A notification the user clicked; the POS screen opens what it points at (e.g. the reservation).
    private val _openRequest = MutableStateFlow<StaffNotification?>(null)
    val openRequest: StateFlow<StaffNotification?> = _openRequest.asStateFlow()
    fun requestOpen(notification: StaffNotification) { _openRequest.value = notification }
    fun openHandled() { _openRequest.value = null }

    private var streamJob: Job? = null
    private var seenIds: Set<String>? = null

    // MOCK (step 7, screens first, 2026-12-02): shift messages made up on the device (Preview cases), kept above the
    // server's until the server sends them. Never sent anywhere.
    private val local = mutableListOf<StaffNotification>()

    /** Shows a made-up notification in the bell and pops it up, as one from the server would. */
    fun showLocal(note: StaffNotification) {
        local.removeAll { it.id == note.id }
        local.add(0, note)
        _state.update { it.copy(items = listOf(note) + it.items.filter { i -> i.id != note.id }, unreadCount = it.unreadCount + 1, available = true, loading = false) }
        _arrivals.tryEmit(note)
    }

    init {
        scope.launch {
            sessionManager.currentUser.collectLatest { user ->
                streamJob?.cancel()
                seenIds = null
                val restaurantId = user?.restaurantId?.takeIf(String::isNotBlank)
                val branchId = user?.defaultBranchId?.takeIf(String::isNotBlank)
                // The Super Admin and support admins: always their own notifications from every restaurant, also while inside
                // one (a request from another restaurant must still reach them; step 6).
                if (user != null && com.saporini.mobile_desktop.core.session.isPlatformAdmin(user)) {
                    _state.value = NotificationsState(loading = true, available = true)
                    while (true) {
                        refreshMine()
                        delay(60_000)
                    }
                }
                if (restaurantId == null || branchId == null) {
                    _state.value = NotificationsState()
                    return@collectLatest
                }
                _state.value = NotificationsState(loading = true, available = true)
                streamJob = scope.launch { api.changes(restaurantId, branchId).collect { refresh(restaurantId, branchId) } }
                // Safety net in case the live connection is down for a while.
                while (true) {
                    refresh(restaurantId, branchId)
                    delay(120_000)
                }
            }
        }
    }

    private suspend fun refresh(restaurantId: String, branchId: String) {
        runCatching {
            val page = api.latest(restaurantId, branchId)
            val unread = api.unreadCount(restaurantId, branchId)
            page.items.map { it.toModel() } to unread
        }.onSuccess { (items, unread) -> apply(items, unread)
        }.onFailure {
            _state.update { it.copy(loading = false) }
        }
    }

    private suspend fun refreshMine() {
        runCatching { api.mine().items.map { it.toModel() } to api.mineUnread() }
            .onSuccess { (items, unread) -> apply(items, unread) }
            .onFailure { _state.update { it.copy(loading = false) } }
    }

    private fun apply(items: List<StaffNotification>, unread: Long) {
        val known = seenIds
        if (known != null) items.filter { !it.read && it.id !in known }.forEach { _arrivals.tryEmit(it) }
        seenIds = items.map { it.id }.toSet() + (known ?: emptySet())
        _state.update { it.copy(items = local + items, unreadCount = unread.toInt() + local.count { n -> !n.read }, loading = false) }
    }

    /** A platform admin's bell reads their own feed from every restaurant, so it marks through that feed too. */
    private fun outside(): Boolean = sessionManager.currentUser.value?.let {
        com.saporini.mobile_desktop.core.session.isPlatformAdmin(it) || it.restaurantId.isNullOrBlank() || it.defaultBranchId.isNullOrBlank()
    } == true

    fun markRead(notification: StaffNotification) {
        if (!notification.canMarkRead) return
        local.indexOfFirst { it.id == notification.id }.takeIf { it >= 0 }?.let { i ->
            local[i] = local[i].copy(read = true)
            _state.update { state ->
                state.copy(items = state.items.map { if (it.id == notification.id) it.copy(read = true) else it },
                    unreadCount = (state.unreadCount - 1).coerceAtLeast(0))
            }
            return
        }
        // Shown read at once; the server follows.
        _state.update { state ->
            state.copy(items = state.items.map { if (it.id == notification.id) it.copy(read = true) else it },
                unreadCount = (state.unreadCount - 1).coerceAtLeast(0))
        }
        if (outside()) {
            scope.launch { runCatching { api.markMineRead(notification.id) }; refreshMine() }
            return
        }
        val user = sessionManager.currentUser.value ?: return
        val restaurantId = user.restaurantId ?: return
        val branchId = user.defaultBranchId ?: return
        scope.launch {
            runCatching { api.markRead(restaurantId, notification.id) }
                .onSuccess {
                    if (sessionManager.currentUser.value?.restaurantId == restaurantId &&
                        sessionManager.currentUser.value?.defaultBranchId == branchId
                    ) refresh(restaurantId, branchId)
                }
        }
    }

    fun markAllRead() {
        local.replaceAll { it.copy(read = true) }
        _state.update { state -> state.copy(items = state.items.map { it.copy(read = true) }, unreadCount = 0) }
        if (outside()) {
            scope.launch { runCatching { api.markAllMineRead() }; refreshMine() }
            return
        }
        val user = sessionManager.currentUser.value ?: return
        val restaurantId = user.restaurantId ?: return
        val branchId = user.defaultBranchId ?: return
        scope.launch {
            runCatching { api.markAllRead(restaurantId, branchId) }
                .onSuccess {
                    if (sessionManager.currentUser.value?.restaurantId == restaurantId &&
                        sessionManager.currentUser.value?.defaultBranchId == branchId
                    ) refresh(restaurantId, branchId)
                }
        }
    }
}

private fun NotificationDto.toModel() = StaffNotification(
    id = id,
    eventCode = eventCode.orEmpty(),
    title = subject?.takeIf(String::isNotBlank) ?: "Notification",
    message = body.orEmpty(),
    referenceType = referenceType,
    referenceId = referenceId,
    createdAt = createdAt,
    read = readAt != null,
    markReadAllowed = markReadAllowed,
    personName = personName?.takeIf(String::isNotBlank),
    tableLabel = tableLabel?.takeIf(String::isNotBlank),
    floor = audience == "FLOOR",
    urgent = urgent,
    restaurantId = restaurantId
)

internal fun NotificationDto.toStaffNotification() = toModel()
