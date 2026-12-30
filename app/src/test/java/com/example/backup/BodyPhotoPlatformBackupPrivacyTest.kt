package com.example.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BodyPhotoPlatformBackupPrivacyTest {
    @Test fun automaticCloudAndDeviceTransferRulesExcludePhotosAndArchives() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val expected = setOf("body-photos", "restored-files", "fitmango-automatic.zip",
            "fitmango-automatic.tmp", "fitmango-before-restore.zip")
        fun excluded(resource: Int): Map<String, Set<String>> {
            val found = mutableMapOf<String, MutableSet<String>>()
            var section = "legacy"
            context.resources.getXml(resource).use { parser ->
                while (parser.next() != XmlPullParser.END_DOCUMENT) {
                    if (parser.eventType != XmlPullParser.START_TAG) continue
                    when (parser.name) {
                        "cloud-backup", "device-transfer" -> section = parser.name
                        "exclude" -> if (parser.getAttributeValue(null, "domain") == "file") {
                            parser.getAttributeValue(null, "path")?.let {
                                found.getOrPut(section) { mutableSetOf() }.add(it)
                            }
                        }
                    }
                }
            }
            return found
        }
        assertTrue(excluded(R.xml.backup_rules)["legacy"].orEmpty().containsAll(expected))
        val modern = excluded(R.xml.data_extraction_rules)
        assertTrue(modern["cloud-backup"].orEmpty().containsAll(expected))
        assertTrue(modern["device-transfer"].orEmpty().containsAll(expected))
    }
}
