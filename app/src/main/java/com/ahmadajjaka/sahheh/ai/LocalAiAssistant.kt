package com.ahmadajjaka.sahheh.ai

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.util.concurrent.Executors

/**
 * Owns one LiteRT-LM engine and conversation on a single dedicated thread.
 * All native lifecycle and generation calls are serialized on that thread.
 */
class LocalAiAssistant(context: Context) : Closeable {
    private val modelManager = LocalAiModelManager(context.applicationContext)
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "sahheh-local-ai").apply { isDaemon = true }
    }
    private val dispatcher: CoroutineDispatcher = executor.asCoroutineDispatcher()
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
        // Do not retain or close a failed Engine initialization.
        created.initialize()
        engine = created
        conversation = created.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(
                    "أنت مساعد صَحّح التعليمي للمدرسين في المناهج السورية. " +
                        "أجب بالعربية الواضحة ما لم يطلب المستخدم الإنجليزية. " +
                        "ساعد في إعداد الأسئلة، شرح الدروس، بناء سلالم التصحيح، " +
                        "وتحليل نتائج الطلاب. لا تخترع مصادر رسمية أو إجابات غير مؤكدة."
                )
            )
        )
    }

    suspend fun ask(prompt: String): String = withContext(dispatcher) {
        require(prompt.isNotBlank()) { "اكتب سؤالاً أولاً." }
        val activeConversation = conversation ?: error("محرك الذكاء الاصطناعي غير مهيأ.")
        val answer = StringBuilder()
        activeConversation.sendMessageStream(prompt).collect { message ->
            if (message.finishReason == null) answer.append(message.text)
        }
        answer.toString().trim()
    }

    suspend fun release() {
        if (released) return
        withContext(dispatcher) {
            conversation?.close()
            conversation = null
            engine?.close()
            engine = null
            released = true
        }
        (dispatcher as? kotlinx.coroutines.ExecutorCoroutineDispatcher)?.close()
    }

    override fun close() {
        // Native objects are released through the suspend release() method.
        // Never block the UI thread waiting for model shutdown.
    }
}
