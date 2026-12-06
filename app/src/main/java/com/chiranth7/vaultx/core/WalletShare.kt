package com.chiranth7.vaultx.core

internal data class WalletShareField(
    val key: String,
    val label: String,
    val value: String,
    val sensitive: Boolean
) {
    val preview: String get() = if (sensitive) "••••••••" else value
}

internal fun CardItem.shareableFields(): List<WalletShareField> = buildList {
    add(WalletShareField("holderName", "Holder Name", holderName, false))
    add(WalletShareField("number", "Card / ID Number", number, true))
    fields.forEachIndexed { index, field ->
        add(WalletShareField("field_" + index, field.label, field.value, true))
    }
}.filter { it.value.isNotBlank() }

internal fun CardItem.shareText(selectedKeys: Set<String>): String = buildString {
    appendLine(title)
    shareableFields().filter { it.key in selectedKeys }.forEach { field ->
        append(field.label)
        append(": ")
        appendLine(field.value)
    }
}
