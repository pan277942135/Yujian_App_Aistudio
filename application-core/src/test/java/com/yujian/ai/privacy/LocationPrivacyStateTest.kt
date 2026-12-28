package com.yujian.ai.privacy

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationPrivacyStateTest {

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = EditorImpl()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        private inner class EditorImpl : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var cleared = false
            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { cleared = true }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (cleared) data.clear()
                pending.forEach { (k, v) -> if (v == null) data.remove(k) else data[k] = v }
                pending.clear()
            }
        }
    }

    @Test
    fun triStateAutoFillIsIsolatedPerOwner() {
        var activeOwner = "guest:g1"
        val prefs = OwnerLocationPreferences(InMemorySharedPreferences()) { activeOwner }

        assertEquals(LocationAutoFillMode.UNASKED, prefs.getAutoFillMode())
        prefs.setAutoFillMode(LocationAutoFillMode.ENABLED)
        assertEquals(LocationAutoFillMode.ENABLED, prefs.getAutoFillMode())

        activeOwner = "account:u1"
        assertEquals(LocationAutoFillMode.UNASKED, prefs.getAutoFillMode())
        prefs.setAutoFillMode(LocationAutoFillMode.DISABLED)
        assertEquals(LocationAutoFillMode.DISABLED, prefs.getAutoFillMode())

        activeOwner = "guest:g2"
        assertEquals(LocationAutoFillMode.UNASKED, prefs.getAutoFillMode())

        activeOwner = "guest:g1"
        assertEquals(LocationAutoFillMode.ENABLED, prefs.getAutoFillMode())
    }

    @Test
    fun recentsStoreFiveShowThreeExcludingCurrentPerOwner() {
        var activeOwner = "account:u10"
        val prefs = OwnerLocationPreferences(InMemorySharedPreferences()) { activeOwner }

        (1..6).forEach { idx ->
            prefs.commitRecentOnSave(SavedPlaceEntry("钓点$idx", "杭州"))
        }
        val stored = prefs.readAllRecents()
        assertEquals(5, stored.size)
        assertEquals(listOf("钓点6", "钓点5", "钓点4", "钓点3", "钓点2"), stored.map { it.name })

        // Show up to 3, excluding current place even with extra whitespace/case
        val visibleExcluding6 = prefs.visibleRecents(currentPlaceName = " 钓点6 ")
        assertEquals(listOf("钓点5", "钓点4", "钓点3"), visibleExcluding6.map { it.name })

        // Switching user sees zero recents from u10 and clearing does not touch u10
        activeOwner = "guest:g10"
        assertTrue(prefs.readAllRecents().isEmpty())
        prefs.commitRecentOnSave(SavedPlaceEntry("游客钓点", "千岛湖"))
        prefs.clearRecents()
        assertTrue(prefs.readAllRecents().isEmpty())

        activeOwner = "account:u10"
        assertEquals(5, prefs.readAllRecents().size)
    }

    @Test
    fun unicodeInputLimitNeverSplitsSurrogatePairsAndFlags41stCodePoint() {
        val thirtyNine = "千".repeat(39)
        val fishEmoji = "\uD83D\uDC1F" // 🐟 (2 UTF-16 chars, 1 Unicode code point)
        val waveEmoji = "\uD83C\uDF0A" // 🌊

        val exactly40 = LocationInputValidator.validateAndLimit(thirtyNine + fishEmoji)
        assertFalse(exactly40.exceededLimit)
        assertFalse(exactly40.truncated)
        assertEquals(40, LocationInputValidator.codePointCount(exactly40.normalizedText))
        assertTrue(exactly40.normalizedText.endsWith(fishEmoji))

        val fortyOne = LocationInputValidator.validateAndLimit(thirtyNine + fishEmoji + waveEmoji)
        assertTrue(fortyOne.exceededLimit)
        assertTrue(fortyOne.truncated)
        assertEquals(40, LocationInputValidator.codePointCount(fortyOne.normalizedText))
        assertTrue(fortyOne.normalizedText.endsWith(fishEmoji))
        assertFalse(fortyOne.normalizedText.contains("\uD83C"))

        assertEquals("A B", LocationInputValidator.cleanForSave("  A\nB  "))
        assertNull(LocationInputValidator.cleanForSave("   \n  "))
    }

    @Test
    fun api30PlusGrantHonorsOneTimeAmbiguityAndServicesOff() {
        val api30Granted = LocationPermissionInspector.evaluateStatus(
            fineGranted = true,
            coarseGranted = false,
            servicesEnabled = true,
            askedBefore = true,
            permanentlyDenied = false,
            apiLevel = 30,
        )
        assertEquals(LocationPermissionStatus.GRANTED_ONE_TIME_AMBIGUOUS, api30Granted.status)
        assertTrue(api30Granted.settingsLabel.contains("仅这一次"))
        assertFalse(api30Granted.settingsLabel == "使用期间")

        val api28Granted = LocationPermissionInspector.evaluateStatus(
            fineGranted = false,
            coarseGranted = true,
            servicesEnabled = true,
            askedBefore = true,
            permanentlyDenied = false,
            apiLevel = 28,
        )
        assertEquals(LocationPermissionStatus.GRANTED_PERSISTENT_OR_SESSION, api28Granted.status)

        val servicesOff = LocationPermissionInspector.evaluateStatus(
            fineGranted = true,
            coarseGranted = true,
            servicesEnabled = false,
            askedBefore = true,
            permanentlyDenied = false,
            apiLevel = 34,
        )
        assertEquals(LocationPermissionStatus.SERVICES_DISABLED, servicesOff.status)

        val notRequested = LocationPermissionInspector.evaluateStatus(
            fineGranted = false,
            coarseGranted = false,
            servicesEnabled = true,
            askedBefore = false,
            permanentlyDenied = false,
            apiLevel = 34,
        )
        assertEquals(LocationPermissionStatus.NOT_REQUESTED, notRequested.status)
    }
}
