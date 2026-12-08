package cz.demo.sttwhisper.cli;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CliArgumentsTest {

    @Test
    void parsesLiveModeWithModelAndMic() {
        CliArguments args = CliArguments.parse(new String[]{
                "--live",
                "--mic", "2",
                "--model", "large-v3-turbo-q5_0",
                "--model-dir", "/tmp/models",
                "--language", "cs",
                "--threads", "6",
                "--gpu",
                "--timestamps",
                "--output", "out/live.txt"
        });

        assertTrue(args.live());
        assertEquals(2, args.micIndex());
        assertEquals("large-v3-turbo-q5_0", args.model());
        assertEquals("/tmp/models", args.modelDir());
        assertEquals("cs", args.language());
        assertEquals(6, args.threads());
        assertEquals(Boolean.TRUE, args.useGpu());
        assertTrue(args.timestamps());
        assertEquals(Path.of("out/live.txt"), args.outputFile());
        assertFalse(args.help());
    }

    @Test
    void allowsHelpListMicsAndListModelsWithoutMode() {
        assertTrue(CliArguments.parse(new String[]{"--help"}).help());
        assertTrue(CliArguments.parse(new String[]{"--list-mics"}).listMics());
        assertTrue(CliArguments.parse(new String[]{"--list-models"}).listModels());
    }

    @Test
    void rejectsMissingModeOrConflictingModes() {
        assertThrows(IllegalArgumentException.class, () -> CliArguments.parse(new String[]{"--model", "small"}));
        assertThrows(IllegalArgumentException.class, () -> CliArguments.parse(new String[]{"--live", "--file", "a.wav"}));
        assertThrows(IllegalArgumentException.class, () -> CliArguments.parse(new String[]{"--record", "0"}));
        assertThrows(IllegalArgumentException.class, () -> CliArguments.parse(new String[]{"--threads", "0"}));
    }
}
