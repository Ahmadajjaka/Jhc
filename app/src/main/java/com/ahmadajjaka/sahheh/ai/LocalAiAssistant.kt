package com.ahmadajjaka.sahheh.ai

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/**
 * Owns one LiteRT-LM engine and conversation on a single dedicated thread.
 * Native lifecycle and generation calls are serialized on that thread.
 */
class LocalAiAssistant(private val context: Context) {
    private val modelManager = LocalAiModelManager(context.applicationContext)
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "sahheh-local-ai").apply { isDaemon = true }
    }
    private val dispatcher: ExecutorCoroutineDispatcher = executor.asCoroutineDispatcher()
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var released = false

    suspend fun initialize() = withContext(dispatcher) {
        check(!released) { "تم إغلاق محرك الذكاء الاصطناعي." }
        if (conversation != null) return@withContext
        check(modelManager.modelFile.isFile) { "نزّل نموذج Qwen3 المحلي أولاً." }

        val created = Engine(
            EngineConfig(
                modelPath = modelManager.modelFile.absolutePath,
                backend = Backend.CPU(),
                cacheDir = context.cacheDir.absolutePath
            )
        )
        try {
            created.initialize()
            val createdConversation = created.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(
                        "أنت مساعد صَحّح التعليمي للمدرسين في المناهج السورية. " +
                            "أجب بالعربية الواضحة ما لم يطلب المستخدم الإنجليزية. " +
                            "ساعد في إعداد الأسئلة، شرح الدروس، بناء سلالم التصحيح، " +
                            "وتحليل نتائج الطلاب. لا تخترع مصادر رسمية أو إجابات غير مؤكدة."
                    ),
                    maxOutputToken = 512,
                    thinkingConfig = ThinkingConfig(
                        enableThinking = false,
                        thinkingTokenBudget = 0
                    )
                )
            )
            // Publish only after both native initialization steps succeed.
            engine = created
            conversation = createdConversation
        } catch (failure: Throwable) {
            // Avoid leaking native memory if initialization or conversation creation fails.
            runCatching { created.close() }
            throw failure
        }
    }

    suspend fun ask(prompt: String): String = withContext(dispatcher) {
        check(!released) { "تم إغلاق محرك الذكاء الاصطناعي." }
        require(prompt.isNotBlank()) { "اكتب سؤالاً أولاً." }
        require(prompt.length <= 8_000) { "السؤال طويل جداً؛ اختصره إلى 8000 حرف أو أقل." }
        val activeConversation = conversation ?: error("محرك الذكاء الاصطناعي غير مهيأ.")
        val answer = StringBuilder()
        activeConversation.sendMessageAsync(
            prompt.trim(),
            extraContext = emptyMap<String, Any>()
        ).collect { message ->
            answer.append(message.toString())
        }
        answer.toString().trim().ifBlank {
            "لم يُرجع النموذج إجابة نصية. جرّب صياغة السؤال بطريقة أخرى."
        }
    }

    suspend fun release() {
        withContext(dispatcher) {
            if (released) return@withContext
            released = true
            val oldConversation = conversation
            val oldEngine = engine
            conversation = null
            engine = null
            // A conversation-close failure must not prevent releasing the native engine.
            runCatching { oldConversation?.close() }
            runCatching { oldEngine?.close() }
        }
        dispatcher.close()
    }
}
