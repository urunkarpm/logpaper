package com.yourapp.hinglishai.utils

import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.io.IOException

/**
 * AudioRecorder handles audio recording for voice-to-text functionality.
 * Uses MediaRecorder to capture audio in PCM format for speech recognition.
 */
class AudioRecorder {

    private var mediaRecorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var isRecording = false

    /**
     * Start recording audio.
     * @param outputDir Directory to store the recorded audio file
     * @return true if recording started successfully, false otherwise
     */
    fun startRecording(outputDir: File): Boolean {
        if (isRecording) return false

        try {
            // Create temporary output file
            outputFile = File.createTempFile("voice_input_", ".pcm", outputDir)

            mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(outputDir.context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.RAW_AMR)
                setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB)
                setOutputFile(outputFile.absolutePath)
                prepare()
            }

            mediaRecorder?.start()
            isRecording = true
            return true

        } catch (e: IOException) {
            e.printStackTrace()
            cleanup()
            return false
        } catch (e: IllegalStateException) {
            e.printStackTrace()
            cleanup()
            return false
        }
    }

    /**
     * Stop recording and return the audio file.
     * @return The recorded audio file, or null if recording failed
     */
    fun stopRecording(): File? {
        if (!isRecording) return null

        try {
            mediaRecorder?.apply {
                stop()
                reset()
            }
            isRecording = false
            return outputFile

        } catch (e: RuntimeException) {
            // Stop sometimes throws RuntimeException if recording was too short
            e.printStackTrace()
            return outputFile

        } finally {
            cleanup()
        }
    }

    /**
     * Cancel recording and delete the temporary file.
     */
    fun cancelRecording() {
        stopRecording()
        outputFile?.delete()
        outputFile = null
    }

    /**
     * Check if currently recording.
     */
    fun isCurrentlyRecording(): Boolean = isRecording

    /**
     * Get the current audio file (if recording has stopped).
     */
    fun getAudioFile(): File? = outputFile

    /**
     * Clean up MediaRecorder resources.
     */
    private fun cleanup() {
        try {
            mediaRecorder?.apply {
                reset()
                release()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            mediaRecorder = null
        }
    }

    /**
     * Delete any temporary audio files.
     * Call this when the recorder is no longer needed.
     */
    fun deleteTemporaryFiles() {
        cleanup()
        outputFile?.delete()
        outputFile = null
    }
}
