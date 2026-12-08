package cz.demo.sttapp.model;

public record TranscriptSegment(
        double start,
        double end,
        String text
) {
}
