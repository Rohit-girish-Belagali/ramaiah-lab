package codelab.client;

import codelab.mail.Messages;
import java.util.*;
import java.util.regex.Pattern;

/** Turns spreadsheet rows into a student list, finding the columns by their headings. */
public final class StudentSheet {
    /** @param problem why this row cannot be imported, or an empty string */
    public record Row(String username, String name, String email, String problem) {}

    private static final Pattern ROLL = Pattern.compile("roll|reg(ister|istration)?\\s*(no|num|number)?|usn|user\\s*name|student\\s*id|^id$");
    private static final Pattern NAME = Pattern.compile("name");
    private static final Pattern MAIL = Pattern.compile("e-?mail|mail\\s*id");
    private static final int HEADER_SEARCH = 15;

    private StudentSheet() {}

    private static int find(List<String> header, Pattern what, Set<Integer> taken) {
        for (int i = 0; i < header.size(); i++) {
            if (!taken.contains(i) && what.matcher(header.get(i).strip().toLowerCase(Locale.ROOT)).find()) {
                taken.add(i);
                return i;
            }
        }
        return -1;
    }

    public static List<Row> parse(List<List<String>> table) {
        int roll = 0, name = 1, mail = 2, start = 0;
        // College sheets often have a title above the table, so look a few rows down for the headings.
        for (int r = 0; r < Math.min(HEADER_SEARCH, table.size()); r++) {
            Set<Integer> taken = new HashSet<>();
            int e = find(table.get(r), MAIL, taken);
            int id = find(table.get(r), ROLL, taken);
            int n = find(table.get(r), NAME, taken);
            if (id >= 0 && n >= 0) {
                roll = id;
                name = n;
                mail = e;
                start = r + 1;
                break;
            }
        }
        List<Row> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int r = start; r < table.size(); r++) {
            List<String> cells = table.get(r);
            String username = cell(cells, roll), full = cell(cells, name), email = cell(cells, mail);
            if (username.isEmpty() && full.isEmpty() && email.isEmpty()) continue;
            out.add(check(username, full, email, seen));
        }
        return out;
    }

    private static Row check(String username, String name, String email, Set<String> seen) {
        String problem = "";
        if (!username.matches("[A-Za-z0-9._-]{3,30}")) problem = "Roll number needs 3–30 letters or digits";
        else if (name.isEmpty() || name.length() > 60) problem = "Name is missing or too long";
        else if (!email.isEmpty() && !Messages.validAddress(email)) problem = "Email address is not valid";
        else if (!seen.add(username.toLowerCase(Locale.ROOT))) problem = "Listed twice";
        return new Row(username, name, email, problem);
    }

    private static String cell(List<String> cells, int index) {
        return index >= 0 && index < cells.size() ? cells.get(index).replaceAll("\\s+", " ").strip() : "";
    }

    public static List<List<String>> template() {
        return List.of(List.of("Roll Number", "Name", "Email"),
                List.of("25EXAMPLE001", "Asha Example", "asha@example.com"),
                List.of("25EXAMPLE002", "Ravi Example", "ravi@example.com"));
    }
}
