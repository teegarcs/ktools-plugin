package com.teegarcs.ktools

import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.teegarcs.ktools.agent.MonkeyAgent
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.yaml.snakeyaml.Yaml
import java.io.InputStream

@RunWith(AndroidJUnit4::class)
class MainAIUITest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
     fun runDynamicTest() {
        val vm = MainViewModel()
        composeTestRule.setContent {
            val state = vm.viewState.collectAsState().value
            MainUI.BuildUI(state, vm)
        }

        composeTestRule.runYml(loadSteps("steps.yml"))

    }

    @Test
    fun runAITestIncrementTwo() {
        val vm = MainViewModel()
        composeTestRule.setContent {
            val state = vm.viewState.collectAsState().value
            MainUI.BuildUI(state, vm)
        }
        runBlocking {
            MonkeyAgent(composeTestRule).buildAgent().run("Click the button to increment the counter by 2 and confirm the counter incremented by two.")
        }
    }


    @Test
    fun runAITestIncrementUpAndDown() {
        val vm = MainViewModel()
        composeTestRule.setContent {
            val state = vm.viewState.collectAsState().value
            MainUI.BuildUI(state, vm)
        }
        runBlocking {
            MonkeyAgent(composeTestRule).buildAgent().run("Increment the counter up until you reach 3. Then decrement the counter to -1")
        }
    }

    private fun ComposeContentTestRule.runYml(steps:  List<Map<String, Any>>){
        steps.forEach { step ->
            val action = step["step"] as String
            when (action) {
                "click" -> {
                    val text = step["text"] as String
                    composeTestRule.onNodeWithText(text).performClick()
                }
            }
            // Optional: Add a small delay to observe the test execution
            Thread.sleep(500)
        }
    }

    /**
     * Loads and parses a YAML file from the test assets folder.
     * @param fileName The name of the YAML file in the 'assets' directory.
     * @return A list of maps, where each map represents a step.
     */
    private fun loadSteps(fileName: String): List<Map<String, Any>> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val inputStream: InputStream = instrumentation.targetContext.assets.open(fileName)
        val yaml = Yaml()
        return yaml.load(inputStream)
    }

}