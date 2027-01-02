package com.ldstudio.micarassistant

import com.ldstudio.micarassistant.domain.UpdatePolicy
import com.ldstudio.micarassistant.domain.UpdateReleaseParser
import com.ldstudio.micarassistant.domain.VersionCompare
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyTest {
    @Test
    fun versionCompareHandlesPrefixAndMultiDigits() {
        assertTrue(VersionCompare.isNewer("v1.13.0", "1.12.1"))
        assertTrue(VersionCompare.isNewer("1.12.10", "1.12.9"))
        assertTrue(VersionCompare.isNewer("1.13", "1.12.1"))
        assertFalse(VersionCompare.isNewer("1.12.1", "1.12.1"))
        assertFalse(VersionCompare.isNewer("v1.9.4", "1.10.0"))
        assertFalse(VersionCompare.isNewer("", "1.12.1"))
        assertFalse(VersionCompare.isNewer("abc", "1.12.1"))
        assertEquals("1.13.0", VersionCompare.normalize(" v1.13.0 "))
    }

    @Test
    fun autoPromptRespectsIgnoreAndSnooze() {
        // 正常提醒
        assertTrue(UpdatePolicy.shouldAutoPrompt("1.13.0", "", "", "", "2027-01-03"))
        // 忽略当前版本：不再提醒
        assertFalse(UpdatePolicy.shouldAutoPrompt("1.13.0", "1.13.0", "", "", "2027-01-03"))
        // 更高版本出现：即使旧版本被忽略也提醒
        assertTrue(UpdatePolicy.shouldAutoPrompt("1.13.1", "1.13.0", "", "", "2027-01-03"))
        // 当天延后：同日抑制
        assertFalse(UpdatePolicy.shouldAutoPrompt("1.13.0", "", "1.13.0", "2027-01-03", "2027-01-03"))
        // 次日检查：重新提醒
        assertTrue(UpdatePolicy.shouldAutoPrompt("1.13.0", "", "1.13.0", "2027-01-03", "2027-01-04"))
        // 次日出现更高版本：提醒新版本
        assertTrue(UpdatePolicy.shouldAutoPrompt("1.13.2", "", "1.13.0", "2027-01-03", "2027-01-04"))
    }

    @Test
    fun releaseParserReadsLatestResponseAndSkipsNonNewerOrPrerelease() {
        val json = """
            {
              "tag_name": "v1.13.0",
              "name": "v1.13.0",
              "body": "新增更新提醒功能。\n修复若干问题。",
              "html_url": "https://github.com/wilsonwys/micar-assistant-android/releases/tag/v1.13.0",
              "draft": false,
              "prerelease": false
            }
        """.trimIndent()
        val info = UpdateReleaseParser.parse(json, "1.12.1")
        assertNotNull(info)
        assertEquals("1.13.0", info!!.version)
        assertEquals("新增更新提醒功能。\n修复若干问题。", info.notes)
        assertTrue(info.htmlUrl.endsWith("/v1.13.0"))
        // 已是最新或更旧 → 无更新
        assertNull(UpdateReleaseParser.parse(json, "1.13.0"))
        assertNull(UpdateReleaseParser.parse(json, "1.14.0"))
        // 预发布 / 草稿 → 忽略
        assertNull(UpdateReleaseParser.parse(json.replace("\"prerelease\": false", "\"prerelease\": true"), "1.12.1"))
        assertNull(UpdateReleaseParser.parse(json.replace("\"draft\": false", "\"draft\": true"), "1.12.1"))
        // 非法响应 → null
        assertNull(UpdateReleaseParser.parse("not json", "1.12.1"))
    }
}
