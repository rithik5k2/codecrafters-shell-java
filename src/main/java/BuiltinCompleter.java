import java.util.HashSet;
import java.util.List;
import org.jline.reader.*;

public class BuiltinCompleter implements Completer {

    private HashSet<String> hs;

    public BuiltinCompleter(HashSet<String> hs) {
        this.hs = hs;
    }

    @Override
    public void complete(LineReader reader, ParsedLine line, List<Candidate> candidates) {
        String word = line.word();
        for (String cmd : hs) {
            if (cmd.startsWith(word)) {
                candidates.add(new Candidate(cmd));
            }
        }
    }
}
