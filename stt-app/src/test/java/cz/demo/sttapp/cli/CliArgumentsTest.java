package cz.demo.sttapp.cli;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CliArgumentsTest {

    @Test
    void parsesFileAndOptionalFlags() {
        CliArguments args = CliArguments.parse(new String[]{
                "--file", "audio/test.wav",
                "--language", "en",
                "--model", "base",
                "--timestamps",
                "--json",
                "--output", "out/result.json"
        });

        assertEquals(Path.of("audio/test.wav"), args.file());
        assertEquals("en", args.language());
        assertEquals("base", args.model());
        assertTrue(args.timestamps());
        assertTrue(args.jsonOutput());
        assertEquals(Path.of("out/result.json"), args.outputFile());
        assertFalse(args.help());
        assertFalse(args.live());
        assertFalse(args.listMics());
    }

    @Test
    void parsesLiveAndMicOptions() {
        CliArguments args = CliArguments.parse(new String[]{"--live", "--mic", "2", "--language", "cs"});
        assertTrue(args.live());
        assertEquals(2, args.micIndex());
        assertEquals("cs", args.language());
    }

    @Test
    void parsesListModelsAndModelDir() {
        CliArguments args = CliArguments.parse(new String[]{"--list-models", "--model-dir", "/tmp/models"});
        assertTrue(args.listModels());
        assertEquals("/tmp/models", args.modelDir());
    }

    @Test
    void parsesListMicsWithoutInput() {
        CliArguments args = CliArguments.parse(new String[]{"--list-mics"});
        assertTrue(args.listMics());
    }

    @Test
    void rejectsLiveCombinedWithFile() {
        assertThrows(IllegalArgumentException.class, () -> CliArguments.parse(new String[]{
                "--live",
                "--file", "a.wav"
        }));
    }

    @Test
    void parsesHelpWithoutInput() {
        CliArguments args = CliArguments.parse(new String[]{"--help"});
        assertTrue(args.help());
    }

    @Test
    void rejectsMissingInput() {
        assertThrows(IllegalArgumentException.class, () -> CliArguments.parse(new String[]{"--language", "cs"}));
    }

    @Test
    void rejectsBothFileAndRecord() {
        assertThrows(IllegalArgumentException.class, () -> CliArguments.parse(new String[]{
                "--file", "a.wav",
                "--record", "5"
        }));
    }

    @Test
    void rejectsNonPositiveRecordSeconds() {
        assertThrows(IllegalArgumentException.class, () -> CliArguments.parse(new String[]{
                "--record", "0"
        }));
    }
}
