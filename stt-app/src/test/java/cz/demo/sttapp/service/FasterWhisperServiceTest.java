package cz.demo.sttapp.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import cz.demo.sttapp.config.SttProperties;
import cz.demo.sttapp.model.TranscriptionResult;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FasterWhisperServiceTest {

    @Test
    void buildsCommandWithDefaultsAndOverrides() {
        SttProperties props = new SttProperties();
        props.setPythonExecutable("/opt/venv/bin/python");
        props.setScriptPath("scripts/transcribe.py");
        props.setModel("small");
        props.setModelDir("/tmp/whisper-models");
        props.setLanguage("cs");
        props.setVadFilter(true);

        FasterWhisperService service = new FasterWhisperService(props, new ObjectMapper());
        List<String> cmd = service.buildCommand(Path.of("audio/sample.wav"), "en", "large-v3-turbo", null, null);

        assertEquals("/opt/venv/bin/python", cmd.get(0));
        assertEquals("scripts/transcribe.py", cmd.get(1));
        assertTrue(cmd.contains("--model"));
        assertEquals("large-v3-turbo", cmd.get(cmd.indexOf("--model") + 1));
        assertEquals("/tmp/whisper-models", cmd.get(cmd.indexOf("--model-dir") + 1));
        assertEquals("en", cmd.get(cmd.indexOf("--language") + 1));
        assertEquals("cpu", cmd.get(cmd.indexOf("--device") + 1));
        assertTrue(cmd.contains("--vad-filter"));
    }

    @Test
    void parsesJsonEvenWhenPrecededByWarningLines() throws Exception {
        FasterWhisperService service = new FasterWhisperService(new SttProperties(), new ObjectMapper());
        String output = """
                UserWarning: something non-fatal
                {"text":"Ahoj světe","language":"cs","languageProbability":0.99,"duration":1.5,"segments":[{"start":0.0,"end":1.5,"text":"Ahoj světe"}]}
                """;

        TranscriptionResult result = service.parseOutput(output);
        assertFalse(result.hasError());
        assertEquals("Ahoj světe", result.text());
        assertEquals("cs", result.language());
        assertEquals(1, result.segments().size());
    }
}
