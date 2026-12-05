package pgn;

public class GameFactory {

    public static Game createGame(final PGNGameTags tags,
                                  final String gameText,
                                  final String outcome) {
        try {
            java.util.Map<String, String> header = new java.util.LinkedHashMap<>(tags.asMap());
            header.put("Result", outcome);
            PgnGame game = PgnCodec.read(header, gameText);
            java.util.List<String> moves = game.moves().stream()
                    .map(move -> San.format(move.getBoard(), move)).toList();
            return new ValidGame(tags, moves, outcome);
        } catch(final IllegalArgumentException e) {
            return new InvalidGame(tags, gameText, outcome);
        }
    }
}
