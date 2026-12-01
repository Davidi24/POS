package com.saporini.mobile_desktop.notifications

import com.saporini.mobile_desktop.core.network.ApiConfig
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.sse.sse
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.serialization.Serializable
import kotlin.time.Duration.Companion.seconds

@Serializable
data class NotificationDto(
    val id: String,
    val restaurantId: String? = null,
    val branchId: String? = null,
    val eventCode: String? = null,
    val priority: String? = null,
    val subject: String? = null,
    val body: String? = null,
    val referenceType: String? = null,
    val referenceId: String? = null,
    val readAt: String? = null,
    val createdAt: String? = null,
    val markReadAllowed: Boolean = false,
    // Step 6 (V151): whose table or order it is (or who did it), the table, FLOOR = every till on the floor, urgent.
    val personName: String? = null,
    val tableLabel: String? = null,
    val audience: String? = null,
    val urgent: Boolean = false
)

@Serializable
data class NotificationPreferenceDto(
    val channel: String,
    val eventCode: String,
    val enabled: Boolean
)

/** What a till or tablet shows on the floor ([on] = it shows them, [sound] = it plays a sound for new ones). */
@Serializable
data class FloorFeedDto(
    val on: Boolean = true,
    val sound: Boolean = true,
    val notifications: List<NotificationDto> = emptyList()
)

@Serializable
data class NotificationPageDto(
    val items: List<NotificationDto> = emptyList(),
    val totalElements: Long = 0
)

// Staff notifications (e.g. a new reservation) from the back end's notification feed.
class NotificationApi(
    private val client: HttpClient,
    private val baseUrlProvider: () -> String = { ApiConfig.BASE_URL }
) {
    private fun path(restaurantId: String) = "${baseUrlProvider().trimEnd('/')}/restaurants/${restaurantId.encodeURLPathPart()}/notifications"

    // Only personal notifications: the feed also holds a technical change log that isn't meant for people.
    suspend fun latest(restaurantId: String, branchId: String, size: Int = 30): NotificationPageDto =
        client.get(path(restaurantId)) {
            parameter("branchId", branchId)
            parameter("personalOnly", true)
            parameter("size", size)
            parameter("direction", "desc")
        }.body()

    suspend fun unreadCount(restaurantId: String, branchId: String): Long =
        client.get(path(restaurantId)) {
            parameter("branchId", branchId)
            parameter("personalOnly", true)
            parameter("unreadOnly", true)
            parameter("size", 1)
        }.body<NotificationPageDto>().totalElements

    // A person's own notifications from every restaurant: support admins work outside restaurants (step 6).
    private fun minePath() = "${baseUrlProvider().trimEnd('/')}/notifications/mine"

    suspend fun mine(size: Int = 30): NotificationPageDto =
        client.get(minePath()) { parameter("size", size) }.body()

    suspend fun mineUnread(): Long =
        client.get(minePath()) { parameter("unreadOnly", true); parameter("size", 1) }.body<NotificationPageDto>().totalElements

    suspend fun markMineRead(notificationId: String) {
        client.post("${minePath()}/${notificationId.encodeURLPathPart()}/read")
    }

    suspend fun markAllMineRead() {
        client.post("${minePath()}/read-all")
    }

    // Profile → Notifications: the phone switches, stored as preferences on the PUSH channel by kind (step 6).
    suspend fun preferences(): List<NotificationPreferenceDto> =
        client.get("${baseUrlProvider().trimEnd('/')}/notifications/preferences").body()

    suspend fun savePreferences(preferences: List<NotificationPreferenceDto>): List<NotificationPreferenceDto> =
        client.put("${baseUrlProvider().trimEnd('/')}/notifications/preferences") {
            contentType(io.ktor.http.ContentType.Application.Json)
            setBody(preferences)
        }.body()

    // Profile → My problems: what this person reported from this restaurant.
    suspend fun myProblems(restaurantId: String): List<com.saporini.mobile_desktop.admin.people.PlatformRequestDto> =
        client.get("${baseUrlProvider().trimEnd('/')}/restaurants/${restaurantId.encodeURLPathPart()}/requests/mine").body()

    // A till or tablet's floor notifications (its device secret, no sign-in needed: it shows them on the PIN screen too).
    suspend fun floor(deviceId: String, secret: String): FloorFeedDto =
        client.get("${baseUrlProvider().trimEnd('/')}/public/devices/${deviceId.encodeURLPathPart()}/floor-notifications") {
            headers.append("X-Device-Secret", secret)
        }.body()

    suspend fun markRead(restaurantId: String, notificationId: String) {
        client.post("${path(restaurantId)}/${notificationId.encodeURLPathPart()}/read")
    }

    suspend fun markAllRead(restaurantId: String, branchId: String) {
        client.post("${path(restaurantId)}/read-all") { parameter("branchId", branchId) }
    }

    // Emits whenever something new may be there; reconnects on its own.
    fun changes(restaurantId: String, branchId: String): Flow<Unit> = flow {
        val url = "${path(restaurantId)}/stream?branchId=${branchId.encodeURLPathPart()}"
        while (currentCoroutineContext().isActive) {
            try {
                client.sse(urlString = url, request = {
                    timeout {
                        requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                        socketTimeoutMillis = 60_000L
                    }
                }, reconnectionTime = 3.seconds) {
                    incoming.collect { event ->
                        if (event.event == "connected" || event.event == "notification") emit(Unit)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // The authenticated client refreshes credentials on reconnect.
            }
            delay(3.seconds)
        }
    }
}
