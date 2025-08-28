package com.teegarcs.ktools.agent

import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.agent.config.AIAgentConfig
import ai.koog.agents.core.dsl.builder.forwardTo
import ai.koog.agents.core.dsl.builder.strategy
import ai.koog.agents.core.dsl.extension.nodeExecuteMultipleTools
import ai.koog.agents.core.dsl.extension.nodeLLMRequestMultiple
import ai.koog.agents.core.dsl.extension.nodeLLMSendMultipleToolResults
import ai.koog.agents.core.dsl.extension.onMultipleToolCalls
import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.ToolArgs
import ai.koog.agents.core.tools.ToolDescriptor
import ai.koog.agents.core.tools.ToolParameterDescriptor
import ai.koog.agents.core.tools.ToolParameterType
import ai.koog.agents.core.tools.ToolRegistry
import ai.koog.agents.core.tools.ToolResult
import ai.koog.agents.ext.tool.ExitTool
import ai.koog.agents.features.eventHandler.feature.handleEvents
import ai.koog.prompt.dsl.prompt
import ai.koog.prompt.executor.clients.google.GoogleModels
import ai.koog.prompt.executor.llms.all.simpleGoogleAIExecutor
import android.util.Log
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.test.espresso.Espresso.pressBack
import kotlinx.serialization.Serializable

class MonkeyAgent(private val testRule: ComposeContentTestRule) {

    private val executor = simpleGoogleAIExecutor("//")

    private val toolRegistry = ToolRegistry {
        tool(DeviceTools.CaptureUI(testRule))
        tool(DeviceTools.ClickTool(testRule))
        tool(DeviceTools.ScrollDownTool(testRule))
        tool(DeviceTools.ScrollUpTool(testRule))
        tool(DeviceTools.ScrollLeftTool(testRule))
        tool(DeviceTools.ScrollRightTool(testRule))
        tool(DeviceTools.NavigateBackTool(testRule))
        tool(DeviceTools.TextInputTool(testRule))
        tool(DeviceTools.LongPressTool(testRule))
        tool(ExitTool)
    }

    private val agentStrategy = strategy("monkey") {
        val nodeRequestLLM by nodeLLMRequestMultiple()
        val nodeExecuteToolMultiple by nodeExecuteMultipleTools(parallelTools = false)
        val nodeSendToolResultMultiple by nodeLLMSendMultipleToolResults()

        edge(nodeStart forwardTo nodeRequestLLM)

        edge(
            nodeRequestLLM forwardTo nodeExecuteToolMultiple
                    onMultipleToolCalls { true }
        )

        edge(
            nodeExecuteToolMultiple forwardTo nodeFinish
                    onCondition { it.singleOrNull()?.tool == ExitTool.name }
                    transformed { it.single().result!!.toStringDefault() }
        )

        edge(nodeExecuteToolMultiple forwardTo nodeSendToolResultMultiple)

        edge(
            (nodeSendToolResultMultiple forwardTo nodeExecuteToolMultiple)
                    onMultipleToolCalls { true }
        )

    }

    fun buildAgent(): AIAgent<String, String> {
        val agentConfig = AIAgentConfig(
            prompt = prompt("monkey-prompt") {
                system(
                    """
                    You mobile app tester.
                    Your job is to take in an instruction prompt of a general test to perform.
                    Make a plan on what you think you will have to do to perform the test with the tools provided.
                    Use the plan and tools provided to perform the test by interacting with the device through the tools. 
                    Once you are complete, provide an output about whether you were able to complete the test and exit.  
                    """.trimIndent()
                )
            },
            model = GoogleModels.Gemini2_5Pro,
            maxAgentIterations = 50
        )

        return AIAgent(
            promptExecutor = executor,
            strategy = agentStrategy,
            agentConfig = agentConfig,
            toolRegistry = toolRegistry,
        ) {
            handleEvents {
                onBeforeAgentStarted {
                    Log.i("******", "Before Agent Started")
                }
                onBeforeNode {
                    Log.i("******", "Before Node -- Name:${it.node.name}, Input: ${it.input}")
                }
                onAfterNode {
                    Log.i("******", "After Node -- Name:${it.node.name}, Output: ${it.output}")
                }
                onAfterLLMCall {
                    Log.i("******", "After LLMCall -- Prompt:${it.prompt}, Responses: ${it.responses}")
                }
                onToolCall {
                    Log.i("******", "On Tool Call -- Name:${it.tool.name}, Args: ${it.toolArgs}")
                }

                onAgentRunError {
                    Log.i("******", "On Agent Error -- Error:${it.throwable.message}")
                }

                onAgentFinished { ctx ->
                    Log.i("******", "Before Agent Started")
                }
            }
        }
    }

}

abstract class DeviceTools(
    name: String,
    description: String,
) : Tool<DeviceTools.Args, DeviceTools.Result>() {

    @Serializable
    class Args(
        val tagId: String = "",
        val textId: String = "",
        val contentDescription: String = "",
        val inputText: String = ""
    ) : ToolArgs

    @Serializable
    class Result(val screenHierarchy: String, val stack: String?) : ToolResult {
        override fun toStringDefault(): String {
            return "Interaction Result: ${stack ?: "success"}, New Screen View Hierarchy: $screenHierarchy"
        }
    }

    final override val argsSerializer = Args.serializer()

    final override val descriptor = ToolDescriptor(
        name = name, description = description, requiredParameters = listOf(
            ToolParameterDescriptor(
                name = "tagId",
                description = "An identifier for the device element to interact with that is an id or tag attribute. Default is empty if not provided. Not used by NavigateBackTool. For TextInputTool, this identifies the target input field.",
                type = ToolParameterType.String,
            ),
            ToolParameterDescriptor(
                name = "textId",
                description = "An identifier for the device element to interact with that is a text label. Default is empty if not provided. Not used by NavigateBackTool. For TextInputTool, this identifies the target input field.",
                type = ToolParameterType.String,
            ),
            ToolParameterDescriptor(
                name = "contentDescription",
                description = "An identifier for the device element to interact with that is a content description. Default is empty if not provided. Not used by NavigateBackTool. For TextInputTool, this identifies the target input field.",
                type = ToolParameterType.String,
            ),
            ToolParameterDescriptor(
                name = "inputText",
                description = "The text to input into a field. Only used by TextInputTool. Default is empty.",
                type = ToolParameterType.String,
            ),
        )
    )

    class CaptureUI(
        val testRule: ComposeContentTestRule
    ) : DeviceTools(
        name = "Capture",
        description = "Provides a view hierarchy of the current screen. Does not use tagId, textId, contentDescription, or input. Simply returns a text based understanding of what is on the screen."
    ) {
        override suspend fun execute(args: Args): Result {
            val hierarchy = testRule.onRoot().printToString()
            return Result(
                screenHierarchy = hierarchy,
                stack = null
            )
        }
    }

    class ClickTool(
        val testRule: ComposeContentTestRule
    ) : DeviceTools(
        name = "Click",
        description = "Click on a device element using the provided tagId, textId, and/or contentDescription. Does not use inputText."
    ) {
        override suspend fun execute(args: Args): Result {
            val hierarchy = testRule.onRoot().printToString()
            if (args.textId.isEmpty() && args.tagId.isEmpty() && args.contentDescription.isEmpty()) {
                return Result(
                    screenHierarchy = hierarchy,
                    stack = "Error: Must provide one of tagId, textId, or contentDescription for ClickTool."
                )
            }
            try {
                if (args.textId.isNotEmpty()) {
                    testRule.onNodeWithText(args.textId).performClick()
                } else if (args.tagId.isNotEmpty()) {
                    testRule.onNodeWithTag(args.tagId).performClick()
                } else if (args.contentDescription.isNotEmpty()) {
                    testRule.onNodeWithContentDescription(args.contentDescription).performClick()
                }
                return Result(
                    screenHierarchy = testRule.onRoot().printToString(),
                    stack = null
                )
            } catch (e: AssertionError) {
                return Result(
                    screenHierarchy = hierarchy,
                    stack = "Error: Element not found for Click: textId='${args.textId}', tagId='${args.tagId}', contentDescription='${args.contentDescription}'. ${e.message}"
                )
            }
        }
    }

    class ScrollDownTool(
        val testRule: ComposeContentTestRule
    ) : DeviceTools(
        name = "ScrollDown",
        description = "Scrolls down on the current screen or view to reveal content below. This tool can use tagId, textId, or contentDescription to target a specific scrollable element, otherwise it scrolls the root view. Does not use inputText."
    ) {
        override suspend fun execute(args: Args): Result {
            val hierarchy = testRule.onRoot().printToString()
            try {
                val node = if (args.textId.isNotEmpty()) {
                    testRule.onNodeWithText(args.textId)
                } else if (args.tagId.isNotEmpty()) {
                    testRule.onNodeWithTag(args.tagId)
                } else if (args.contentDescription.isNotEmpty()) {
                    testRule.onNodeWithContentDescription(args.contentDescription)
                } else {
                    testRule.onRoot()
                }
                node.performTouchInput { swipeUp() } // Swipe UP to scroll content DOWN
                return Result(
                    screenHierarchy = testRule.onRoot().printToString(),
                    stack = null
                )
            } catch (e: AssertionError) {
                return Result(
                    screenHierarchy = hierarchy,
                    stack = "Error: Element not found for ScrollDown: textId='${args.textId}', tagId='${args.tagId}', contentDescription='${args.contentDescription}'. ${e.message}"
                )
            }
        }
    }

    class ScrollUpTool(
        val testRule: ComposeContentTestRule
    ) : DeviceTools(
        name = "ScrollUp",
        description = "Scrolls up on the current screen or view to reveal content above. This tool can use tagId, textId, or contentDescription to target a specific scrollable element, otherwise it scrolls the root view. Does not use inputText."
    ) {
        override suspend fun execute(args: Args): Result {
            val hierarchy = testRule.onRoot().printToString()
            try {
                val node = if (args.textId.isNotEmpty()) {
                    testRule.onNodeWithText(args.textId)
                } else if (args.tagId.isNotEmpty()) {
                    testRule.onNodeWithTag(args.tagId)
                } else if (args.contentDescription.isNotEmpty()) {
                    testRule.onNodeWithContentDescription(args.contentDescription)
                } else {
                    testRule.onRoot()
                }
                node.performTouchInput { swipeDown() } // Swipe DOWN to scroll content UP
                return Result(
                    screenHierarchy = testRule.onRoot().printToString(),
                    stack = null
                )
            } catch (e: AssertionError) {
                return Result(
                    screenHierarchy = hierarchy,
                    stack = "Error: Element not found for ScrollUp: textId='${args.textId}', tagId='${args.tagId}', contentDescription='${args.contentDescription}'. ${e.message}"
                )
            }
        }
    }

    class ScrollLeftTool(
        val testRule: ComposeContentTestRule
    ) : DeviceTools(
        name = "ScrollLeft",
        description = "Scrolls left on the current screen or view to reveal content to the right. This tool can use tagId, textId, or contentDescription to target a specific scrollable element, otherwise it scrolls the root view. Does not use inputText."
    ) {
        override suspend fun execute(args: Args): Result {
            val hierarchy = testRule.onRoot().printToString()
            try {
                val node = if (args.textId.isNotEmpty()) {
                    testRule.onNodeWithText(args.textId)
                } else if (args.tagId.isNotEmpty()) {
                    testRule.onNodeWithTag(args.tagId)
                } else if (args.contentDescription.isNotEmpty()) {
                    testRule.onNodeWithContentDescription(args.contentDescription)
                } else {
                    testRule.onRoot()
                }
                node.performTouchInput { swipeRight() } // Swipe RIGHT to scroll content LEFT
                return Result(
                    screenHierarchy = testRule.onRoot().printToString(),
                    stack = null
                )
            } catch (e: AssertionError) {
                return Result(
                    screenHierarchy = hierarchy,
                    stack = "Error: Element not found for ScrollLeft: textId='${args.textId}', tagId='${args.tagId}', contentDescription='${args.contentDescription}'. ${e.message}"
                )
            }
        }
    }

    class ScrollRightTool(
        val testRule: ComposeContentTestRule
    ) : DeviceTools(
        name = "ScrollRight",
        description = "Scrolls right on the current screen or view to reveal content to the left. This tool can use tagId, textId, or contentDescription to target a specific scrollable element, otherwise it scrolls the root view. Does not use inputText."
    ) {
        override suspend fun execute(args: Args): Result {
            val hierarchy = testRule.onRoot().printToString()
            try {
                val node = if (args.textId.isNotEmpty()) {
                    testRule.onNodeWithText(args.textId)
                } else if (args.tagId.isNotEmpty()) {
                    testRule.onNodeWithTag(args.tagId)
                } else if (args.contentDescription.isNotEmpty()) {
                    testRule.onNodeWithContentDescription(args.contentDescription)
                } else {
                    testRule.onRoot()
                }
                node.performTouchInput { swipeLeft() } // Swipe LEFT to scroll content RIGHT
                return Result(
                    screenHierarchy = testRule.onRoot().printToString(),
                    stack = null
                )
            } catch (e: AssertionError) {
                return Result(
                    screenHierarchy = hierarchy,
                    stack = "Error: Element not found for ScrollRight: textId='${args.textId}', tagId='${args.tagId}', contentDescription='${args.contentDescription}'. ${e.message}"
                )
            }
        }
    }

    class NavigateBackTool(
        val testRule: ComposeContentTestRule
    ) : DeviceTools(
        name = "NavigateBack",
        description = "Performs a system back navigation. This tool does not use tagId, textId, contentDescription, or inputText."
    ) {
        override suspend fun execute(args: Args): Result {
            // Ensure activity is available. If not, this might be an issue with test setup.
            try {
                pressBack()
                return Result(
                    screenHierarchy = testRule.onRoot().printToString(),
                    stack = null
                )
            } catch (e: Exception) {
                return Result(
                    screenHierarchy = testRule.onRoot().printToString(),
                    stack = "Error during NavigateBack: ${e.message}"
                )
            }
        }
    }

    class TextInputTool(
        val testRule: ComposeContentTestRule
    ) : DeviceTools(
        name = "TextInput",
        description = "Inputs the provided text into a target UI element identified by tagId, textId, or contentDescription."
    ) {
        override suspend fun execute(args: Args): Result {
            val hierarchy = testRule.onRoot().printToString()
            if (args.inputText.isEmpty()) {
                return Result(
                    screenHierarchy = hierarchy,
                    stack = "Error: inputText cannot be empty for TextInputTool."
                )
            }
            if (args.textId.isEmpty() && args.tagId.isEmpty() && args.contentDescription.isEmpty()) {
                return Result(
                    screenHierarchy = hierarchy,
                    stack = "Error: Must provide one of tagId, textId, or contentDescription for TextInputTool."
                )
            }

            try {
                val node = if (args.textId.isNotEmpty()) {
                    testRule.onNodeWithText(args.textId)
                } else if (args.tagId.isNotEmpty()) {
                    testRule.onNodeWithTag(args.tagId)
                } else { // contentDescription must be non-empty due to the check above
                    testRule.onNodeWithContentDescription(args.contentDescription)
                }
                node.performTextInput(args.inputText)
                return Result(
                    screenHierarchy = testRule.onRoot().printToString(),
                    stack = null
                )
            } catch (e: AssertionError) { // Catch assertion errors if node not found/interactable
                return Result(
                    screenHierarchy = hierarchy,
                    stack = "Error: Element not found or not interactable for TextInput: textId='${args.textId}', tagId='${args.tagId}', contentDescription='${args.contentDescription}'. ${e.message}"
                )
            }
        }
    }

    class LongPressTool(
        val testRule: ComposeContentTestRule
    ) : DeviceTools(
        name = "LongPress",
        description = "Performs a long press on a UI element identified by tagId, textId, or contentDescription. Does not use inputText."
    ) {
        override suspend fun execute(args: Args): Result {
            val hierarchy = testRule.onRoot().printToString()
            if (args.textId.isEmpty() && args.tagId.isEmpty() && args.contentDescription.isEmpty()) {
                return Result(
                    screenHierarchy = hierarchy,
                    stack = "Error: Must provide one of tagId, textId, or contentDescription for LongPressTool."
                )
            }

            try {
                val node = if (args.textId.isNotEmpty()) {
                    testRule.onNodeWithText(args.textId)
                } else if (args.tagId.isNotEmpty()) {
                    testRule.onNodeWithTag(args.tagId)
                } else { // contentDescription must be non-empty
                    testRule.onNodeWithContentDescription(args.contentDescription)
                }
                node.performTouchInput { longClick() }
                return Result(
                    screenHierarchy = testRule.onRoot().printToString(),
                    stack = null
                )
            } catch (e: AssertionError) {
                return Result(
                    screenHierarchy = hierarchy,
                    stack = "Error: Element not found for LongPress: textId='${args.textId}', tagId='${args.tagId}', contentDescription='${args.contentDescription}'. ${e.message}"
                )
            }
        }
    }

}
