package cz.demo.sttwhisper.model;

public record TranscriptSegment(
        double start,
        double end,
        String text
) {
}
