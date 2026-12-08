package cz.demo.sttwhisper.model;

import java.util.List;

public record TranscriptionResult(
        String text,
        String language,
        double duration,
        List<TranscriptSegment> segments
) {
}
