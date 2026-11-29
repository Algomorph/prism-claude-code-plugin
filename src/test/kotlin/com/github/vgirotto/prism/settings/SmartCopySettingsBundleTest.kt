package com.github.vgirotto.prism.settings

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.util.Properties

/** Guards the Smart copy setting's strings in every shipped locale's own file, not the English one it falls back to. */
class SmartCopySettingsBundleTest {

    @ParameterizedTest
    @ValueSource(strings = ["", "_pt", "_es"])
    fun `every locale has the Smart copy strings`(suffix: String) {
        val file = "/messages/PrismBundle$suffix.properties"
        val strings = Properties()
        javaClass.getResourceAsStream(file)!!.reader(Charsets.UTF_8).use(strings::load)
        for (key in listOf("settings.smart.copy", "settings.smart.copy.comment")) {
            val value = strings.getProperty(key)
            assertNotNull(value, "missing '$key' in $file")
            assertFalse(value.isBlank(), "blank '$key' in $file")
        }
    }
}
