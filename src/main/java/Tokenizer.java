import java.util.ArrayList;
import java.util.List;

public class Tokenizer {

    public static String[] tokenizeInput(String input) {
        State state = State.NORMAL;
        StringBuilder current = new StringBuilder();
        List<String> tokens = new ArrayList<>();

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            switch (state) {
                case NORMAL:
                    if (ch == '\'') state = State.IN_SINGLE_QUOTE;
                    else if (ch == '"') state = State.IN_DOUBLE_QUOTE;

                    else if (ch == '1' && i + 2 < input.length()
                            && input.charAt(i + 1) == '>'
                            && input.charAt(i + 2) == '>') {
                        flush(tokens, current);
                        tokens.add("1>>");
                        i += 2;
                    }

                    else if (ch == '1' && i + 1 < input.length()
                            && input.charAt(i + 1) == '>') {
                        flush(tokens, current);
                        tokens.add("1>");
                        i++;
                    }

                    else if (ch == '2' && i + 2 < input.length()
                            && input.charAt(i + 1) == '>'
                            && input.charAt(i + 2) == '>') {
                        flush(tokens, current);
                        tokens.add("2>>");
                        i += 2;
                    }

                    else if (ch == '2' && i + 1 < input.length()
                            && input.charAt(i + 1) == '>') {
                        flush(tokens, current);
                        tokens.add("2>");
                        i++;
                    }

                    else if (ch == '>' && i + 1 < input.length()
                            && input.charAt(i + 1) == '>') {
                        flush(tokens, current);
                        tokens.add(">>");
                        i++;
                    }

                    else if (ch == '>') {
                        flush(tokens, current);
                        tokens.add(">");
                    }

                    else if (Character.isWhitespace(ch)) {
                        flush(tokens, current);
                    }

                    else if (ch == '\\' && i + 1 < input.length()) {
                        current.append(input.charAt(++i));
                    }

                    else current.append(ch);
                    break;

                case IN_SINGLE_QUOTE:
                    if (ch == '\'') state = State.NORMAL;
                    else current.append(ch);
                    break;

                case IN_DOUBLE_QUOTE:
                    if (ch == '"') state = State.NORMAL;
                    else if (ch == '\\' && i + 1 < input.length()) {
                        char next = input.charAt(i + 1);
                        if (next == '"' || next == '\\' || next == '$' || next == '`') {
                            current.append(next);
                            i++;
                        } else current.append('\\');
                    } else current.append(ch);
                    break;
            }
        }

        flush(tokens, current);
        return tokens.toArray(new String[0]);
    }

    public static String[] tokenizeEcho(String input) {
        State state = State.NORMAL;
        StringBuilder current = new StringBuilder();
        List<String> tokens = new ArrayList<>();

        tokens.add("echo");

        int i = 4;
        while (i < input.length() && Character.isWhitespace(input.charAt(i))) i++;

        for (; i < input.length(); i++) {
            char ch = input.charAt(i);

            switch (state) {
                case NORMAL:
                    if (ch == '\'') state = State.IN_SINGLE_QUOTE;
                    else if (ch == '"') state = State.IN_DOUBLE_QUOTE;

                    else if (ch == '1' && i + 1 < input.length() && input.charAt(i + 1) == '>') {
                        flush(tokens, current);
                        if (i + 2 < input.length() && input.charAt(i + 2) == '>') {
                            tokens.add("1>>");
                            i += 2;
                        } else {
                            tokens.add("1>");
                            i++;
                        }
                    }

                    else if (ch == '2' && i + 1 < input.length() && input.charAt(i + 1) == '>') {
                        flush(tokens, current);
                        if (i + 2 < input.length() && input.charAt(i + 2) == '>') {
                            tokens.add("2>>");
                            i += 2;
                        } else {
                            tokens.add("2>");
                            i++;
                        }
                    }

                    else if (ch == '>') {
                        flush(tokens, current);
                        if (i + 1 < input.length() && input.charAt(i + 1) == '>') {
                            tokens.add(">>");
                            i++;
                        } else tokens.add(">");
                    }

                    else if (Character.isWhitespace(ch)) flush(tokens, current);
                    else if (ch == '\\' && i + 1 < input.length()) current.append(input.charAt(++i));
                    else current.append(ch);
                    break;

                case IN_SINGLE_QUOTE:
                    if (ch == '\'') state = State.NORMAL;
                    else current.append(ch);
                    break;

                case IN_DOUBLE_QUOTE:
                    if (ch == '"') state = State.NORMAL;
                    else if (ch == '\\' && i + 1 < input.length()) {
                        char next = input.charAt(i + 1);
                        if (next == '"' || next == '\\' || next == '$' || next == '`') {
                            current.append(next);
                            i++;
                        } else current.append('\\');
                    } else current.append(ch);
                    break;
            }
        }

        flush(tokens, current);
        return tokens.toArray(new String[0]);
    }

    private static void flush(List<String> tokens, StringBuilder current) {
        if (current.length() > 0) {
            tokens.add(current.toString());
            current.setLength(0);
        }
    }
}
