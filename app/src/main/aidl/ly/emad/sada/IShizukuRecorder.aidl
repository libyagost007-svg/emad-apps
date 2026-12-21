package ly.emad.sada;

interface IShizukuRecorder {
    void start(String path, int sampleRate) = 1;
    void stop() = 2;
    boolean isRecording() = 3;
    int peak() = 4;
    String lastError() = 5;
    void destroy() = 16777114;
}
