package com.fandian.mobile

import android.content.Context
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal object ProfileLanguageModel {
    private const val digest="7f4030143c1c477224c5434f8272c662a8b042079a0a584f0a27a1684fe2e1fa"
    private const val length=522640096L
    private val lock=Mutex()
    private const val schema="""{"type":"object","required":["facts"],"properties":{"facts":{"type":"array","items":{"type":"object","required":["field","quote"],"properties":{"field":{"type":"string","enum":["age","heightCm","weightKg","sex","activity"]},"quote":{"type":"string"}}}}}}"""
    private const val instruction="只摘录说话者本人明确说明的当前年龄、身高、体重、公式性别参数和活动量。每个字段的 quote 逐字复制原句并保留单位。跳过别人的资料、目标、否定、过去和未提及的信息，没有依据时返回空 facts 数组。"

    private suspend fun weights(context:Context):File {
        val dir=File(context.noBackupFilesDir,"profile-language")
        if(!dir.isDirectory && !dir.mkdirs())throw IOException("模型目录不可用")
        val result=File(dir,"$digest.gguf")
        if(result.length()==length)return result
        val staging=File(dir,"weights.partial")
        val sha=MessageDigest.getInstance("SHA-256")
        context.assets.open("companion/qwen3-0.6b-q4.gguf").use { input ->
            staging.outputStream().buffered().use { output ->
                val chunk=ByteArray(256*1024)
                while(true) {
                    currentCoroutineContext().ensureActive()
                    val n=input.read(chunk)
                    if(n<0)break
                    output.write(chunk,0,n)
                    sha.update(chunk,0,n)
                }
            }
        }
        if(staging.length()!=length || sha.digest().joinToString(""){"%02x".format(it)}!=digest || !staging.renameTo(result))
            throw IOException("模型未能完整就绪")
        return result
    }

    suspend fun extract(context:Context,utterance:String):List<ProfileQuote>? = withContext(Dispatchers.IO) {
        lock.withLock {
            val lib=File(context.applicationInfo.nativeLibraryDir)
            val executable=File(lib,"libfandian_profile.so")
            if(!executable.canExecute())return@withLock null
            try {
                val model=weights(context)
                val text=utterance.take(320).replace("<|","〈|")
                val prompt="<|im_start|>system\n$instruction<|im_end|>\n<|im_start|>user\n$text<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n"
                val builder=ProcessBuilder(executable.path,"-m",model.path,"-ngl","0","-t","2","-c","1536","-n","240",
                    "--no-warmup","--no-conversation","--no-display-prompt","--simple-io","--no-escape","--temp","0",
                    "--json-schema",schema,"-p",prompt)
                builder.directory(lib)
                builder.environment()["LD_LIBRARY_PATH"]=lib.path
                builder.redirectError(File("/dev/null"))
                val process=builder.start()
                try {
                    process.outputStream.close()
                    withTimeoutOrNull(35_000) {
                        while(!process.waitFor(100,TimeUnit.MILLISECONDS))currentCoroutineContext().ensureActive()
                        if(process.exitValue()!=0)return@withTimeoutOrNull null
                        val output=process.inputStream.bufferedReader().use { it.readText() }.trim().removeSuffix("[end of text]").trim()
                        val facts=JsonParser.parseString(output).asJsonObject.getAsJsonArray("facts")
                        facts.take(12).mapNotNull { node ->
                            val item=node.asJsonObject
                            val field=item.get("field")?.asString
                            val quote=item.get("quote")?.asString
                            if(field==null || quote.isNullOrBlank())null else ProfileQuote(field,quote)
                        }
                    }
                } finally {
                    if(process.isAlive)process.destroyForcibly()
                    process.inputStream.close()
                }
            } catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(_:Exception) { null }
        }
    }
}
