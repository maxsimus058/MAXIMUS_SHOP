package com.maximus.shop.model

enum class Aisle(val title: String, val emoji: String) {
    PRODUCE("Овощи и фрукты", "🥬"),
    DAIRY("Молочка и яйца", "🥛"),
    MEAT("Мясо, птица и рыба", "🥩"),
    BAKERY("Хлеб и выпечка", "🍞"),
    GROCERY("Бакалея и крупы", "🥫"),
    DRINKS("Напитки", "🥤"),
    HOME("Химия и дом", "🧴"),
    OTHER("Другое", "📦")
}

data class ShopItem(
    val id: String,
    val name: String,
    val aisle: Aisle,
    val isChecked: Boolean = false,
    val isMissing: Boolean = false,
    val isNew: Boolean = true,
    val source: String = "Вручную",
    val price: Double? = null,
    val addedAt: Long = System.currentTimeMillis()
)

data class HistoryTrip(
    val id: String,
    val completedAt: Long,
    val items: List<String>,
    val totalPrice: Double? = null
)

data class ShopState(
    val items: List<ShopItem> = emptyList(),
    val contacts: List<String> = listOf("зайка"),
    val history: List<HistoryTrip> = emptyList(),
    val keepScreenOn: Boolean = true,
    val groupByAisle: Boolean = true,
    val allowGroups: Boolean = false,
    val lastInterceptInfo: String = ""
)
