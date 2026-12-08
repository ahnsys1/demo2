package cz.demo.sttapp.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "stt")
public class SttProperties {

    private String pythonExecutable = "python3";
    private String scriptPath = "scripts/transcribe.py";
    private String model = "small";
    private String modelDir;
    private String language = "cs";
    private String device = "cpu";
    private String computeType = "int8";
    private int beamSize = 5;
    private boolean vadFilter = true;
    private long timeoutSeconds = 600;

    public String getPythonExecutable() {
        return pythonExecutable;
    }

    public void setPythonExecutable(String pythonExecutable) {
        this.pythonExecutable = pythonExecutable;
    }

    public String getScriptPath() {
        return scriptPath;
    }

    public void setScriptPath(String scriptPath) {
        this.scriptPath = scriptPath;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getModelDir() {
        return modelDir;
    }

    public void setModelDir(String modelDir) {
        this.modelDir = modelDir;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public String getDevice() {
        return device;
    }

    public void setDevice(String device) {
        this.device = device;
    }

    public String getComputeType() {
        return computeType;
    }

    public void setComputeType(String computeType) {
        this.computeType = computeType;
    }

    public int getBeamSize() {
        return beamSize;
    }

    public void setBeamSize(int beamSize) {
        this.beamSize = beamSize;
    }

    public boolean isVadFilter() {
        return vadFilter;
    }

    public void setVadFilter(boolean vadFilter) {
        this.vadFilter = vadFilter;
    }

    public long getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public void setTimeoutSeconds(long timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds;
    }
}
