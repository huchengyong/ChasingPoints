package cn.dianzaozao.zhuifen.features.match.rules

import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 写动作负载里的标量值。规则只负责原样搬运调用方给的字段。 */
@Serializable(with = MatchActionValueSerializer::class)
sealed interface MatchActionValue {
    data class IntValue(val value: Int) : MatchActionValue
    data class DoubleValue(val value: Double) : MatchActionValue
    data class StringValue(val value: String) : MatchActionValue
    data class BoolValue(val value: Boolean) : MatchActionValue

    fun toJsonElement(): JsonElement = when (this) {
        is IntValue -> JsonPrimitive(value)
        is DoubleValue -> JsonPrimitive(value)
        is StringValue -> JsonPrimitive(value)
        is BoolValue -> JsonPrimitive(value)
    }
}

object MatchActionValueSerializer : KSerializer<MatchActionValue> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("MatchActionValue", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: MatchActionValue) {
        when (value) {
            is MatchActionValue.IntValue -> encoder.encodeInt(value.value)
            is MatchActionValue.DoubleValue -> encoder.encodeDouble(value.value)
            is MatchActionValue.StringValue -> encoder.encodeString(value.value)
            is MatchActionValue.BoolValue -> encoder.encodeBoolean(value.value)
        }
    }

    override fun deserialize(decoder: Decoder): MatchActionValue =
        MatchActionValue.StringValue(decoder.decodeString())
}

/** 逐条对应小程序 `utils/match-action.js` 与 iOS `MatchAction.swift` 的纯规则：客户端动作 ID 与写动作负载。 */
object MatchAction {
    /** 客户端动作序号，跨调用单调递增并对 1000000 取模。 */
    private val sequence = AtomicInteger(0)

    fun createActionId(now: Instant = Instant.now()): String {
        val nextSeq = sequence.updateAndGet { (it + 1) % 1_000_000 }
        val timePart = now.toEpochMilli().toString(36)
        val sequencePart = nextSeq.toString(36).padStart(4, '0')
        val randomPart = Random.nextLong(0L, 2_176_782_336L).toString(36).padStart(6, '0')
        return "ma_${timePart}_${sequencePart}_$randomPart"
    }

    /** 附加 `client_action_id` 与 `base_revision`；客户端还没同步到快照时回退为 0。 */
    fun buildPayload(
        payload: Map<String, MatchActionValue>,
        baseRevision: Int?,
        createActionId: () -> String = { MatchAction.createActionId() },
    ): Map<String, MatchActionValue> = LinkedHashMap<String, MatchActionValue>(payload.size + 2).apply {
        putAll(payload)
        put("client_action_id", MatchActionValue.StringValue(createActionId()))
        put("base_revision", MatchActionValue.IntValue(baseRevision ?: 0))
    }

    fun toJsonObject(payload: Map<String, MatchActionValue>): JsonObject =
        JsonObject(payload.mapValues { (_, v) -> v.toJsonElement() })
}
