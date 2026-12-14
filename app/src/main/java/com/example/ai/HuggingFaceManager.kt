package com.example.ai

import android.content.Context
import android.util.Log
import com.example.data.local.GgufModelEntity
import com.example.data.local.NexusRepository
import com.example.domain.model.GgufFileCandidate
import com.example.domain.model.HuggingFaceRepoItem
import com.example.domain.model.ModelDownloadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "HuggingFaceManager"

class HuggingFaceManager(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val repository: NexusRepository
) {
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeDownloads = ConcurrentHashMap<String, Job>()

    val modelsDir: File
        get() = File(context.filesDir, "models").apply { if (!exists()) mkdirs() }

    val curatedStarterModels: List<GgufFileCandidate> = listOf(
        GgufFileCandidate(
            repoId = "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
            filename = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            quantization = "Q4_K_M",
            sizeBytes = 491_000_000L,
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf"
        ),
        GgufFileCandidate(
            repoId = "bartowski/Llama-3.2-1B-Instruct-GGUF",
            filename = "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            quantization = "Q4_K_M",
            sizeBytes = 808_000_000L,
            downloadUrl = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf"
        ),
        GgufFileCandidate(
            repoId = "HuggingFaceTB/SmolLM2-1.7B-Instruct-GGUF",
            filename = "smollm2-1.7b-instruct-q4_k_m.gguf",
            quantization = "Q4_K_M",
            sizeBytes = 1_060_000_000L,
            downloadUrl = "https://huggingface.co/HuggingFaceTB/SmolLM2-1.7B-Instruct-GGUF/resolve/main/smollm2-1.7b-instruct-q4_k_m.gguf"
        ),
        GgufFileCandidate(
            repoId = "Qwen/Qwen2.5-1.5B-Instruct-GGUF",
            filename = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            quantization = "Q4_K_M",
            sizeBytes = 1_120_000_000L,
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf"
        )
    )

    suspend fun syncLocalModelsOnStartup() = withContext(Dispatchers.IO) {
        val existingFiles = modelsDir.listFiles { file ->
            file.isFile && file.name.endsWith(".gguf", ignoreCase = true)
        }.orEmpty()
        existingFiles.forEach { file ->
            val id = "local/${file.name}"
            val current = repository.getGgufModel(id)
            if (current == null) {
                repository.upsertGgufModel(
                    GgufModelEntity(
                        id = id,
                        repoId = "Lokal gespeichert",
                        filename = file.name,
                        displayName = file.name.removeSuffix(".gguf"),
                        quantization = extractQuantization(file.name),
                        downloadUrl = "",
                        totalBytes = file.length(),
                        downloadedBytes = file.length(),
                        localPath = file.absolutePath,
                        status = ModelDownloadStatus.READY.name
                    )
                )
            }
        }
    }

    suspend fun searchGgufRepos(
        query: String,
        hfToken: String
    ): Result<List<HuggingFaceRepoItem>> = withContext(Dispatchers.IO) {
        return@withContext try {
            val encodedQuery = URLEncoder.encode(query.trim(), "UTF-8")
            val url = if (query.isBlank()) {
                "https://huggingface.co/api/models?filter=gguf&sort=downloads&direction=-1&limit=15"
            } else {
                "https://huggingface.co/api/models?filter=gguf&search=$encodedQuery&sort=downloads&direction=-1&limit=15"
            }

            val req = Request.Builder().url(url).apply {
                if (hfToken.isNotBlank()) {
                    header("Authorization", "Bearer ${hfToken.trim()}")
                }
            }.build()

            httpClient.newCall(req).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("Hugging Face API HTTP ${response.code}")
                    )
                }
                val arr = JSONArray(raw)
                val items = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val repoId = obj.optString("id")
                        if (repoId.isBlank()) continue
                        val tagsArr = obj.optJSONArray("tags") ?: JSONArray()
                        val tags = (0 until minOf(tagsArr.length(), 6)).map { tagsArr.optString(it) }
                        add(
                            HuggingFaceRepoItem(
                                repoId = repoId,
                                author = repoId.substringBefore("/", "huggingface"),
                                downloads = obj.optLong("downloads", 0L),
                                likes = obj.optLong("likes", 0L),
                                tags = tags
                            )
                        )
                    }
                }
                Result.success(items)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "HF search failed", e)
            Result.failure(e)
        }
    }

    suspend fun fetchRepoGgufFiles(
        repoId: String,
        hfToken: String
    ): Result<List<GgufFileCandidate>> = withContext(Dispatchers.IO) {
        return@withContext try {
            val cleanRepo = repoId.trim()
            val url = "https://huggingface.co/api/models/$cleanRepo?blobs=true"
            val req = Request.Builder().url(url).apply {
                if (hfToken.isNotBlank()) {
                    header("Authorization", "Bearer ${hfToken.trim()}")
                }
            }.build()

            httpClient.newCall(req).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("Repository-Abruf fehlgeschlagen (HTTP ${response.code})")
                    )
                }
                val root = JSONObject(raw)
                val siblings = root.optJSONArray("siblings") ?: JSONArray()
                val candidates = buildList {
                    for (i in 0 until siblings.length()) {
                        val sibling = siblings.getJSONObject(i)
                        val rfilename = sibling.optString("rfilename")
                        if (!rfilename.endsWith(".gguf", ignoreCase = true)) continue
                        val size = sibling.optLong(
                            "size",
                            sibling.optJSONObject("lfs")?.optLong("size", 0L) ?: 0L
                        )
                        add(
                            GgufFileCandidate(
                                repoId = cleanRepo,
                                filename = rfilename,
                                quantization = extractQuantization(rfilename),
                                sizeBytes = size,
                                downloadUrl = "https://huggingface.co/$cleanRepo/resolve/main/$rfilename"
                            )
                        )
                    }
                }.sortedBy { it.sizeBytes }
                Result.success(candidates)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to inspect repo $repoId", e)
            Result.failure(e)
        }
    }

    fun startDownload(candidate: GgufFileCandidate, hfToken: String) {
        val modelId = "${candidate.repoId}/${candidate.filename}"
        if (activeDownloads.containsKey(modelId)) return

        val safeFileName = candidate.filename.substringAfterLast('/')
        val targetFile = File(modelsDir, safeFileName)
        val partFile = File(modelsDir, "$safeFileName.part")

        val job = downloadScope.launch {
            try {
                repository.upsertGgufModel(
                    GgufModelEntity(
                        id = modelId,
                        repoId = candidate.repoId,
                        filename = safeFileName,
                        displayName = safeFileName.removeSuffix(".gguf"),
                        quantization = candidate.quantization,
                        downloadUrl = candidate.downloadUrl,
                        totalBytes = candidate.sizeBytes,
                        downloadedBytes = 0L,
                        localPath = targetFile.absolutePath,
                        status = ModelDownloadStatus.DOWNLOADING.name,
                        errorMessage = null
                    )
                )

                val req = Request.Builder()
                    .url(candidate.downloadUrl)
                    .apply {
                        if (hfToken.isNotBlank()) {
                            header("Authorization", "Bearer ${hfToken.trim()}")
                        }
                    }
                    .build()

                httpClient.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("Download fehlgeschlagen (HTTP ${response.code})")
                    }
                    val body = response.body ?: throw IOException("Leerer Download-Stream")
                    val contentLength = body.contentLength().takeIf { it > 0L } ?: candidate.sizeBytes

                    body.byteStream().use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var totalRead = 0L
                            var lastUpdate = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                totalRead += read
                                val now = System.currentTimeMillis()
                                if (now - lastUpdate >= 350L) {
                                    lastUpdate = now
                                    repository.upsertGgufModel(
                                        GgufModelEntity(
                                            id = modelId,
                                            repoId = candidate.repoId,
                                            filename = safeFileName,
                                            displayName = safeFileName.removeSuffix(".gguf"),
                                            quantization = candidate.quantization,
                                            downloadUrl = candidate.downloadUrl,
                                            totalBytes = contentLength,
                                            downloadedBytes = totalRead,
                                            localPath = targetFile.absolutePath,
                                            status = ModelDownloadStatus.DOWNLOADING.name
                                        )
                                    )
                                }
                            }
                            output.flush()
                        }
                    }

                    if (targetFile.exists()) targetFile.delete()
                    if (!partFile.renameTo(targetFile)) {
                        throw IOException("Konnte heruntergeladene GGUF-Datei nicht speichern.")
                    }

                    repository.upsertGgufModel(
                        GgufModelEntity(
                            id = modelId,
                            repoId = candidate.repoId,
                            filename = safeFileName,
                            displayName = safeFileName.removeSuffix(".gguf"),
                            quantization = candidate.quantization,
                            downloadUrl = candidate.downloadUrl,
                            totalBytes = targetFile.length(),
                            downloadedBytes = targetFile.length(),
                            localPath = targetFile.absolutePath,
                            status = ModelDownloadStatus.READY.name
                        )
                    )
                }
            } catch (e: CancellationException) {
                partFile.delete()
                repository.upsertGgufModel(
                    GgufModelEntity(
                        id = modelId,
                        repoId = candidate.repoId,
                        filename = safeFileName,
                        displayName = safeFileName.removeSuffix(".gguf"),
                        quantization = candidate.quantization,
                        downloadUrl = candidate.downloadUrl,
                        totalBytes = candidate.sizeBytes,
                        downloadedBytes = 0L,
                        localPath = targetFile.absolutePath,
                        status = ModelDownloadStatus.AVAILABLE.name,
                        errorMessage = "Download abgebrochen"
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "Download error for $modelId", e)
                partFile.delete()
                repository.upsertGgufModel(
                    GgufModelEntity(
                        id = modelId,
                        repoId = candidate.repoId,
                        filename = safeFileName,
                        displayName = safeFileName.removeSuffix(".gguf"),
                        quantization = candidate.quantization,
                        downloadUrl = candidate.downloadUrl,
                        totalBytes = candidate.sizeBytes,
                        downloadedBytes = 0L,
                        localPath = targetFile.absolutePath,
                        status = ModelDownloadStatus.FAILED.name,
                        errorMessage = e.localizedMessage ?: "Download fehlgeschlagen"
                    )
                )
            } finally {
                activeDownloads.remove(modelId)
            }
        }
        activeDownloads[modelId] = job
    }

    fun cancelDownload(modelId: String) {
        activeDownloads.remove(modelId)?.cancel()
    }

    suspend fun deleteLocalModel(model: GgufModelEntity) = withContext(Dispatchers.IO) {
        activeDownloads.remove(model.id)?.cancel()
        runCatching {
            File(model.localPath).delete()
            File(modelsDir, "${model.filename}.part").delete()
        }
        repository.deleteGgufModel(model.id)
    }

    companion object {
        fun extractQuantization(filename: String): String {
            val match = Regex("(Q\\d_[A-Z0-9_]+|F16|F32|IQ\\d_[A-Z0-9_]+)", RegexOption.IGNORE_CASE)
                .find(filename)
            return match?.value?.uppercase() ?: "GGUF"
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "Größe unbekannt"
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1024.0) {
                String.format("%.2f GB", mb / 1024.0)
            } else {
                String.format("%.0f MB", mb)
            }
        }
    }
}
