package com.maximus.shop.data

import android.content.Context
import com.maximus.shop.model.Aisle
import com.maximus.shop.model.HistoryTrip
import com.maximus.shop.model.ShopItem
import com.maximus.shop.model.ShopState
import com.maximus.shop.parser.ShoppingParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object ShopRepository {
    private const val PREFS_NAME = "maximus_shop_prefs"
    private const val KEY_STATE = "state_json_v1"

    private val _state = MutableStateFlow(ShopState())
    val state: StateFlow<ShopState> = _state.asStateFlow()

    @Volatile
    private var initialized = false

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_STATE, null)
        if (!raw.isNullOrBlank()) {
            _state.value = decodeState(raw)
        } else {
            save(context, _state.value)
        }
        initialized = true
    }

    @Synchronized
    private fun update(context: Context, transform: (ShopState) -> ShopState) {
        init(context)
        val next = transform(_state.value)
        _state.value = next
        save(context, next)
    }

    fun getFrequentItems(state: ShopState, limit: Int = 8): List<String> {
        val counts = linkedMapOf<String, Pair<String, Int>>()
        for (trip in state.history) {
            for (rawName in trip.items) {
                val clean = rawName.trim()
                if (clean.length < 2) continue
                val key = clean.lowercase()
                val cur = counts[key]
                counts[key] = if (cur == null) clean to 1 else cur.first to (cur.second + 1)
            }
        }
        val activeKeys = state.items.filter { !it.isChecked }.map { GroceryDictionary.similarityKey(it.name) }.toSet()
        return counts.entries
            .filter { GroceryDictionary.similarityKey(it.value.first) !in activeKeys }
            .sortedByDescending { it.value.second }
            .take(limit)
            .map { it.value.first }
    }

    // Smart merge (#28): merges "помидоры" + "2 помидора" into 1 row with summed quantity!
    fun addItems(context: Context, names: List<String>, source: String, markAsNew: Boolean): Int {
        if (names.isEmpty()) return 0
        var addedCount = 0
        update(context) { cur ->
            val updatedList = cur.items.toMutableList()
            for (rawName in names) {
                val (qty, cleanName) = GroceryDictionary.extractQuantityAndName(rawName)
                if (cleanName.isBlank()) continue
                val simKey = GroceryDictionary.similarityKey(cleanName)
                val existingIdx = updatedList.indexOfFirst {
                    it.name.equals(cleanName, ignoreCase = true) ||
                        (simKey.length >= 4 && GroceryDictionary.similarityKey(it.name) == simKey)
                }
                if (existingIdx >= 0) {
                    val existing = updatedList[existingIdx]
                    if (existing.isChecked) {
                        updatedList[existingIdx] = existing.copy(
                            quantity = qty,
                            isChecked = false,
                            isMissing = false,
                            isNew = markAsNew,
                            source = source,
                            addedAt = System.currentTimeMillis()
                        )
                        addedCount++
                    } else {
                        val mergedQty = (existing.quantity + qty).coerceAtMost(99)
                        updatedList[existingIdx] = existing.copy(
                            quantity = mergedQty,
                            isNew = markAsNew || existing.isNew,
                            source = source
                        )
                    }
                } else {
                    updatedList.add(
                        0,
                        ShopItem(
                            id = UUID.randomUUID().toString(),
                            name = cleanName,
                            aisle = ShoppingParser.detectAisle(cleanName),
                            quantity = qty,
                            isChecked = false,
                            isMissing = false,
                            isNew = markAsNew,
                            source = source,
                            addedAt = System.currentTimeMillis()
                        )
                    )
                    addedCount++
                }
            }
            cur.copy(items = updatedList)
        }
        return addedCount
    }

    fun restoreItem(context: Context, item: ShopItem) {
        update(context) { cur ->
            if (cur.items.any { it.id == item.id }) cur
            else cur.copy(items = listOf(item) + cur.items)
        }
    }

    fun toggleChecked(context: Context, itemId: String) {
        update(context) { cur ->
            cur.copy(
                items = cur.items.map {
                    if (it.id == itemId) {
                        it.copy(
                            isChecked = !it.isChecked,
                            isMissing = if (!it.isChecked) false else it.isMissing,
                            isNew = false
                        )
                    } else it
                }
            )
        }
    }

    fun toggleMissing(context: Context, itemId: String) {
        update(context) { cur ->
            cur.copy(
                items = cur.items.map {
                    if (it.id == itemId) {
                        it.copy(
                            isMissing = !it.isMissing,
                            isChecked = false,
                            isNew = false
                        )
                    } else it
                }
            )
        }
    }

    fun updateQuantity(context: Context, itemId: String, delta: Int) {
        update(context) { cur ->
            cur.copy(
                items = cur.items.map {
                    if (it.id == itemId) {
                        it.copy(quantity = (it.quantity + delta).coerceIn(1, 99))
                    } else it
                }
            )
        }
    }

    fun updateItemMeta(context: Context, itemId: String, price: Double?, note: String) {
        update(context) { cur ->
            cur.copy(
                items = cur.items.map {
                    if (it.id == itemId) {
                        it.copy(
                            price = price?.takeIf { p -> p >= 0.0 },
                            note = note.trim()
                        )
                    } else it
                }
            )
        }
    }

    fun removeItem(context: Context, itemId: String): ShopItem? {
        var removed: ShopItem? = null
        update(context) { cur ->
            removed = cur.items.firstOrNull { it.id == itemId }
            cur.copy(items = cur.items.filterNot { it.id == itemId })
        }
        return removed
    }

    fun clearNewBadges(context: Context) {
        update(context) { cur ->
            cur.copy(items = cur.items.map { it.copy(isNew = false) })
        }
    }

    fun finishShopping(context: Context, storeName: String = "", discountSaved: Double? = null) {
        update(context) { cur ->
            val checked = cur.items.filter { it.isChecked }
            if (checked.isEmpty()) return@update cur
            val priced = checked.mapNotNull { it.price?.times(it.quantity) }
            val total = if (priced.isNotEmpty()) priced.sum() else null
            val trip = HistoryTrip(
                id = UUID.randomUUID().toString(),
                completedAt = System.currentTimeMillis(),
                items = checked.map { if (it.quantity > 1) "${it.name} ×${it.quantity}" else it.name },
                totalPrice = total,
                discountSaved = discountSaved,
                storeName = storeName.trim()
            )
            cur.copy(
                items = cur.items.filterNot { it.isChecked },
                history = (listOf(trip) + cur.history).take(60)
            )
        }
    }

    fun addReceiptRecord(
        context: Context,
        storeName: String,
        totalPrice: Double?,
        discountSaved: Double?,
        photoPath: String
    ) {
        update(context) { cur ->
            val trip = HistoryTrip(
                id = UUID.randomUUID().toString(),
                completedAt = System.currentTimeMillis(),
                items = listOf(if (storeName.isNotBlank()) "Чек • $storeName" else "Фото чека"),
                totalPrice = totalPrice,
                discountSaved = discountSaved,
                storeName = storeName.trim(),
                receiptPhotoPath = photoPath
            )
            val updatedStores = if (storeName.isNotBlank() && cur.knownStores.none { it.equals(storeName.trim(), ignoreCase = true) }) {
                listOf(storeName.trim()) + cur.knownStores
            } else {
                cur.knownStores
            }
            cur.copy(
                history = (listOf(trip) + cur.history).take(60),
                knownStores = updatedStores
            )
        }
    }

    fun moveAisle(context: Context, aisle: Aisle, up: Boolean) {
        update(context) { cur ->
            val list = cur.aisleOrder.toMutableList()
            val idx = list.indexOf(aisle)
            if (idx < 0) return@update cur
            val target = if (up) idx - 1 else idx + 1
            if (target !in list.indices) return@update cur
            list[idx] = list[target]
            list[target] = aisle
            cur.copy(aisleOrder = list)
        }
    }

    fun clearAllItems(context: Context) {
        update(context) { cur -> cur.copy(items = emptyList()) }
    }

    fun addContact(context: Context, contactName: String) {
        val clean = contactName.trim()
        if (clean.isBlank()) return
        update(context) { cur ->
            val exists = cur.contacts.any {
                ShoppingParser.normalizeContact(it) == ShoppingParser.normalizeContact(clean)
            }
            if (exists) cur else cur.copy(contacts = cur.contacts + clean)
        }
    }

    fun removeContact(context: Context, contactName: String) {
        update(context) { cur ->
            cur.copy(contacts = cur.contacts.filterNot { it == contactName })
        }
    }

    fun setKeepScreenOn(context: Context, enabled: Boolean) {
        update(context) { it.copy(keepScreenOn = enabled) }
    }

    fun setGroupByAisle(context: Context, enabled: Boolean) {
        update(context) { it.copy(groupByAisle = enabled) }
    }

    fun setAllowGroups(context: Context, enabled: Boolean) {
        update(context) { it.copy(allowGroups = enabled) }
    }

    fun setLastInterceptInfo(context: Context, info: String) {
        update(context) { it.copy(lastInterceptInfo = info) }
    }

    fun deleteHistoryTrip(context: Context, tripId: String) {
        update(context) { cur -> cur.copy(history = cur.history.filterNot { it.id == tripId }) }
    }

    private fun save(context: Context, state: ShopState) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_STATE, encodeState(state)).apply()
    }

    private fun encodeState(state: ShopState): String {
        val root = JSONObject()
        root.put("keepScreenOn", state.keepScreenOn)
        root.put("groupByAisle", state.groupByAisle)
        root.put("allowGroups", state.allowGroups)
        root.put("lastInterceptInfo", state.lastInterceptInfo)

        val orderArr = JSONArray()
        state.aisleOrder.forEach { orderArr.put(it.name) }
        root.put("aisleOrder", orderArr)

        val contactsArr = JSONArray()
        state.contacts.forEach { contactsArr.put(it) }
        root.put("contacts", contactsArr)

        val storesArr = JSONArray()
        state.knownStores.forEach { storesArr.put(it) }
        root.put("knownStores", storesArr)

        val itemsArr = JSONArray()
        state.items.forEach { item ->
            itemsArr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("aisle", item.aisle.name)
                    put("quantity", item.quantity)
                    put("note", item.note)
                    put("isChecked", item.isChecked)
                    put("isMissing", item.isMissing)
                    put("isNew", item.isNew)
                    put("source", item.source)
                    if (item.price != null) put("price", item.price)
                    put("addedAt", item.addedAt)
                }
            )
        }
        root.put("items", itemsArr)

        val histArr = JSONArray()
        state.history.forEach { trip ->
            histArr.put(
                JSONObject().apply {
                    put("id", trip.id)
                    put("completedAt", trip.completedAt)
                    put("items", JSONArray(trip.items))
                    if (trip.totalPrice != null) put("totalPrice", trip.totalPrice)
                    if (trip.discountSaved != null) put("discountSaved", trip.discountSaved)
                    put("storeName", trip.storeName)
                    put("receiptPhotoPath", trip.receiptPhotoPath)
                }
            )
        }
        root.put("history", histArr)
        return root.toString()
    }

    private fun decodeState(raw: String): ShopState {
        return try {
            val root = JSONObject(raw)
            val contacts = mutableListOf<String>()
            val cArr = root.optJSONArray("contacts")
            if (cArr != null) {
                for (i in 0 until cArr.length()) {
                    val v = cArr.optString(i)
                    if (v.isNotBlank()) contacts.add(v)
                }
            }
            if (contacts.isEmpty()) contacts.add("зайка")

            val parsedOrder = mutableListOf<Aisle>()
            val oArr = root.optJSONArray("aisleOrder")
            if (oArr != null) {
                for (i in 0 until oArr.length()) {
                    val a = runCatching { Aisle.valueOf(oArr.optString(i)) }.getOrNull()
                    if (a != null && a !in parsedOrder) parsedOrder.add(a)
                }
            }
            Aisle.entries.forEach { if (it !in parsedOrder) parsedOrder.add(it) }

            val stores = mutableListOf<String>()
            val sArr = root.optJSONArray("knownStores")
            if (sArr != null) {
                for (i in 0 until sArr.length()) {
                    val s = sArr.optString(i)
                    if (s.isNotBlank()) stores.add(s)
                }
            }
            val finalStores = if (stores.isNotEmpty()) stores else ShopState().knownStores

            val items = mutableListOf<ShopItem>()
            val iArr = root.optJSONArray("items")
            if (iArr != null) {
                for (i in 0 until iArr.length()) {
                    val o = iArr.optJSONObject(i) ?: continue
                    val aisleName = o.optString("aisle", Aisle.OTHER.name)
                    val aisle = runCatching { Aisle.valueOf(aisleName) }.getOrDefault(Aisle.OTHER)
                    val priceVal = if (o.has("price") && !o.isNull("price")) o.optDouble("price", -1.0) else -1.0
                    items.add(
                        ShopItem(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            name = o.optString("name", ""),
                            aisle = aisle,
                            quantity = o.optInt("quantity", 1).coerceIn(1, 99),
                            note = o.optString("note", ""),
                            isChecked = o.optBoolean("isChecked", false),
                            isMissing = o.optBoolean("isMissing", false),
                            isNew = o.optBoolean("isNew", false),
                            source = o.optString("source", "Вручную"),
                            price = priceVal.takeIf { it >= 0.0 },
                            addedAt = o.optLong("addedAt", System.currentTimeMillis())
                        )
                    )
                }
            }

            val history = mutableListOf<HistoryTrip>()
            val hArr = root.optJSONArray("history")
            if (hArr != null) {
                for (i in 0 until hArr.length()) {
                    val o = hArr.optJSONObject(i) ?: continue
                    val list = mutableListOf<String>()
                    val ia = o.optJSONArray("items")
                    if (ia != null) {
                        for (j in 0 until ia.length()) {
                            val s = ia.optString(j)
                            if (s.isNotBlank()) list.add(s)
                        }
                    }
                    val totalVal = if (o.has("totalPrice") && !o.isNull("totalPrice")) o.optDouble("totalPrice", -1.0) else -1.0
                    val discVal = if (o.has("discountSaved") && !o.isNull("discountSaved")) o.optDouble("discountSaved", -1.0) else -1.0
                    history.add(
                        HistoryTrip(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            completedAt = o.optLong("completedAt", System.currentTimeMillis()),
                            items = list,
                            totalPrice = totalVal.takeIf { it >= 0.0 },
                            discountSaved = discVal.takeIf { it >= 0.0 },
                            storeName = o.optString("storeName", ""),
                            receiptPhotoPath = o.optString("receiptPhotoPath", "")
                        )
                    )
                }
            }

            ShopState(
                items = items.filter { it.name.isNotBlank() },
                contacts = contacts,
                history = history,
                aisleOrder = parsedOrder,
                knownStores = finalStores,
                keepScreenOn = root.optBoolean("keepScreenOn", true),
                groupByAisle = root.optBoolean("groupByAisle", true),
                allowGroups = root.optBoolean("allowGroups", false),
                lastInterceptInfo = root.optString("lastInterceptInfo", "")
            )
        } catch (_: Exception) {
            ShopState()
        }
    }
}
