package com.example.todo.data.remote

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * The `dueDate` field. An absent field and null mean different things, and a nullable String cannot tell them apart:
 * [NotKnown] is the default of the field, so it is what an absent one reads as, and it is not written.
 */
@Serializable(with = DueDateJsonSerializer::class)
internal sealed interface DueDateJson {
    val date: String?

    data object NotKnown : DueDateJson {
        override val date = null
    }

    /** [date] is null when there is no due date. */
    data class Known(override val date: String?) : DueDateJson
}

internal object DueDateJsonSerializer : KSerializer<DueDateJson> {
    private val date = String.serializer().nullable

    override val descriptor = date.descriptor

    override fun serialize(encoder: Encoder, value: DueDateJson) =
        encoder.encodeSerializableValue(date, value.date)

    override fun deserialize(decoder: Decoder): DueDateJson =
        DueDateJson.Known(decoder.decodeSerializableValue(date))
}
