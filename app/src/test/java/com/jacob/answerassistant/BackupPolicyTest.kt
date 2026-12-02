package com.jacob.answerassistant

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/**
 * Regression guard for the privacy hard constraint: screenshots (`filesDir/history`), Room
 * history and the encrypted key prefs must never leave the device through Auto Backup or
 * device-to-device transfer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupPolicyTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun backup_is_disabled_for_the_application() {
        val info = context.packageManager.getApplicationInfo(context.packageName, 0)

        assertThat(info.flags and ApplicationInfo.FLAG_ALLOW_BACKUP).isEqualTo(0)
    }

    @Test
    fun data_extraction_rules_exclude_every_domain_from_cloud_backup_and_device_transfer() {
        val sections = parseExcludes(context)

        assertThat(sections.keys).containsExactly("cloud-backup", "device-transfer")
        for (section in listOf("cloud-backup", "device-transfer")) {
            val excludes = sections.getValue(section)
            assertThat(excludes.keys).containsExactlyElementsIn(EXCLUDED_DOMAINS)
            for (paths in excludes.values) {
                // `path="."` excludes the whole domain, not just a subdirectory.
                assertThat(paths).containsExactly(".")
            }
        }
    }

    /** Section name -> domain -> every `path` attributed to an `<exclude>`. */
    private fun parseExcludes(context: Context): Map<String, Map<String, List<String>>> {
        val parser = context.resources.getXml(R.xml.data_extraction_rules)
        val result = mutableMapOf<String, MutableMap<String, MutableList<String>>>()
        var section: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "cloud-backup", "device-transfer" -> section = parser.name
                    "exclude" -> {
                        val current = section ?: error("exclude outside a section")
                        val domain = parser.getAttributeValue(null, "domain")
                            ?: error("exclude without domain")
                        val path = parser.getAttributeValue(null, "path")
                            ?: error("exclude without path")
                        result.getOrPut(current) { mutableMapOf() }
                            .getOrPut(domain) { mutableListOf() }
                            .add(path)
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    private companion object {
        val EXCLUDED_DOMAINS = setOf(
            "root",
            "file",
            "database",
            "sharedpref",
            "external",
            "device_root",
            "device_file",
            "device_database",
            "device_sharedpref",
        )
    }
}
