package com.ldstudio.micarassistant.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

fun JsonObject.str(key: String): String? {
    val e = this[key] ?: return null
    if (e is JsonNull) return null
    return when (e) {
        is JsonPrimitive -> e.content
        else -> e.toString()
    }
}

fun JsonObject.num(key: String): Double? {
    val e = this[key] ?: return null
    if (e is JsonNull) return null
    return when (e) {
        is JsonPrimitive -> e.doubleOrNull ?: e.content.toDoubleOrNull()
        else -> null
    }
}

fun JsonObject.long(key: String): Long? {
    val e = this[key] ?: return null
    if (e is JsonNull) return null
    return when (e) {
        is JsonPrimitive -> e.longOrNull ?: e.doubleOrNull?.toLong() ?: e.content.toLongOrNull()
        else -> null
    }
}

fun JsonObject.int(key: String): Int? {
    val e = this[key] ?: return null
    if (e is JsonNull) return null
    return when (e) {
        is JsonPrimitive -> e.intOrNull ?: e.doubleOrNull?.toInt() ?: e.content.toIntOrNull()
        else -> null
    }
}

fun JsonObject.obj(key: String): JsonObject? {
    val e = this[key] ?: return null
    if (e is JsonNull) return null
    return runCatching { e.jsonObject }.getOrNull()
}

fun JsonObject.arr(key: String) = runCatching {
    val e = this[key]
    if (e == null || e is JsonNull) emptyList() else e.jsonArray.toList()
}.getOrDefault(emptyList())

fun JsonObject.bool(key: String): Boolean? {
    val e = this[key] ?: return null
    if (e is JsonNull) return null
    return when (e) {
        is JsonPrimitive -> e.content == "true" || e.content == "1"
        else -> null
    }
}

fun JsonElement?.asStringOrNull(): String? {
    if (this == null || this is JsonNull) return null
    return when (this) {
        is JsonPrimitive -> this.content
        else -> this.toString()
    }
}

fun JsonElement?.asDoubleOrNull(): Double? {
    if (this == null || this is JsonNull) return null
    return when (this) {
        is JsonPrimitive -> this.doubleOrNull ?: this.content.toDoubleOrNull()
        else -> null
    }
}

fun JsonElement?.asLongOrNull(): Long? {
    if (this == null || this is JsonNull) return null
    return when (this) {
        is JsonPrimitive -> this.longOrNull ?: this.doubleOrNull?.toLong() ?: this.content.toLongOrNull()
        else -> null
    }
}
