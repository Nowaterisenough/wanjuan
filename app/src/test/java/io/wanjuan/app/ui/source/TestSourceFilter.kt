package io.wanjuan.app.ui.source

import io.wanjuan.app.data.entities.BookSourcePart
import io.wanjuan.app.data.entities.ReplaceRule
import io.wanjuan.app.data.entities.RssSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TestSourceFilter {
    @Test fun groupAndStatusAreIndependentAndGroupMatchesWholeNames() {
        val enabled = BookSourcePart(bookSourceGroup = "A, B", enabled = true, enabledExplore = false)
        val disabled = enabled.copy(enabled = false, hasLoginUrl = true)
        val filter = SourceFilter(SourceStatus.ENABLED, "B")
        assertTrue(filter.matches(enabled))
        assertFalse(filter.matches(disabled))
        assertFalse(filter.matches(enabled.copy(bookSourceGroup = "AB")))
        assertTrue(filter.copy(status = SourceStatus.LOGIN).matches(disabled))
        assertTrue(filter.copy(status = SourceStatus.DISCOVERY_OFF).matches(enabled))
        assertFalse(filter.copy(status = SourceStatus.DISCOVERY_ON).matches(enabled))
        assertTrue(SourceFilter(SourceStatus.UNGROUPED).matches(enabled.copy(bookSourceGroup = null)))
    }

    @Test fun subscriptionRequiresNonBlankLoginAndHasNoDiscoveryState() {
        val rss = RssSource(sourceGroup = "A,B", loginUrl = " ")
        assertTrue(SourceFilter(group = "A").matches(rss))
        assertFalse(SourceFilter(SourceStatus.LOGIN).matches(rss))
        assertTrue(SourceFilter(SourceStatus.LOGIN, "B").matches(rss.copy(loginUrl = "/login")))
        assertFalse(SourceFilter(SourceStatus.DISCOVERY_OFF).matches(rss))
    }

    @Test fun replacementRuleNameDoesNotOverrideItsStatusOrGroup() {
        val rule = ReplaceRule(name = "已启用", isEnabled = false, group = "A,B")
        assertTrue(SourceFilter(SourceStatus.DISABLED, "B").matches(rule))
        assertFalse(SourceFilter(SourceStatus.ENABLED).matches(rule))
        assertFalse(SourceFilter(group = "AB").matches(rule))
        assertTrue(SourceFilter(SourceStatus.UNGROUPED).matches(rule.copy(group = null)))
    }
}
