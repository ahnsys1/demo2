package cz.demo.sttapp.model;

import java.util.List;

public record TranscriptionResult(
        String text,
        String language,
        double languageProbability,
        double duration,
        List<TranscriptSegment> segments,
        String error
) {
    public boolean hasError() {
        return error != null && !error.isBlank();
    }
}
