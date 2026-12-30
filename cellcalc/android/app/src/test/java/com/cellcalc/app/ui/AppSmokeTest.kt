package com.cellcalc.app.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 실제 MainActivity 를 띄워 버튼을 눌러 보는 화면 동작 테스트 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AppSmokeTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun press(vararg keys: String) = keys.forEach { rule.onAllNodesWithText(it, useUnmergedTree = true)[0].performClick() }

    @Test
    fun bracketExpressionAndHistory() {
        press("AC", "{", "[", "(", "1", "+", "2", ")", "×", "3", "]", "+", "4", "}", "÷", "2")
        rule.onNodeWithText("= 6.5").assertExists()      // 실시간 미리보기
        press("=")
        rule.onNodeWithText("= 6.5").assertExists()      // 결과
        // 기록 탭에 남는다
        press("기록")
        rule.onNodeWithText("= 6.5").assertExists()
        rule.onNodeWithText("#1").assertExists()
    }

    @Test
    fun autoCloseAndFunctionAndQuickVat() {
        press("AC", "SUM", "1", "0", "0", ",", "2", "0", "0", "=")
        rule.onNodeWithText("= 300").assertExists()
        press("부가세 포함 ×1.1")
        rule.onNodeWithText("= 330").assertExists()
    }

    @Test
    fun otherTabsOpen() {
        press("거리")
        rule.onNodeWithText("킬로미터").assertExists()
        press("넓이")
        rule.onNodeWithText("제곱미터").assertExists()
        press("환율")
        rule.onNodeWithText("KRW").assertExists()
    }
}
