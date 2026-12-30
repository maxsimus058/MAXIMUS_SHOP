package com.maximus.shop

import com.maximus.shop.model.Aisle
import com.maximus.shop.parser.ShoppingParser
import org.junit.Assert.*
import org.junit.Test

class ShoppingParserTest {

    @Test
    fun matchesZaykaWithEmojiAndCase() {
        assertTrue(ShoppingParser.matchesTrustedContact("Зайка ❤️", listOf("зайка")))
        assertTrue(ShoppingParser.matchesTrustedContact("зайка", listOf("Зайка")))
        assertFalse(ShoppingParser.matchesTrustedContact("Работа", listOf("зайка")))
    }

    @Test
    fun parsesRussianShoppingMessage() {
        val msg = "Привет, если успеешь купи пожалуйста молоко, 2 огурца, сыр и хлеб"
        val items = ShoppingParser.parseItems(msg, requireHeuristic = true)
        assertEquals(listOf("Молоко", "2 огурца", "Сыр", "Хлеб"), items)
    }

    @Test
    fun parsesMultilineHebrewAndRussian() {
        val msg = "חלב\nבצל\nкурица"
        val items = ShoppingParser.parseItems(msg, requireHeuristic = true)
        assertEquals(3, items.size)
        assertEquals(Aisle.DAIRY, ShoppingParser.detectAisle("חלב"))
        assertEquals(Aisle.PRODUCE, ShoppingParser.detectAisle("בצל"))
        assertEquals(Aisle.MEAT, ShoppingParser.detectAisle("Курица"))
    }

    @Test
    fun ignoresCasualChat() {
        val msg = "Ты скоро будешь дома?"
        assertTrue(ShoppingParser.parseItems(msg, requireHeuristic = true).isEmpty())
    }
}
