package com.honor.callrecorder;

interface IRecorderService {
    // Returns "VOICE_CALL", "VOICE_COMMUNICATION", "VOICE_RECOGNITION", or "ERROR:<msg>"
    String startRecording(String outputPath, int preferredSource) = 1;
    boolean stopRecording() = 2;
    boolean isRecording() = 3;
    String getActiveSource() = 4;
    // Captures all internal playback (media, VoIP/voice-communication, notifications...) plus optional microphone mix.
    // Returns "INTERNAL+MIC", "INTERNAL" or "ERROR:<msg>"
    String startInternalCapture(String outputPath, boolean includeMic) = 5;
    String startInternalCaptureWithDsp(String outputPath, boolean includeMic, boolean enhanceVoice) = 6;
    void destroy() = 16777114;
}
