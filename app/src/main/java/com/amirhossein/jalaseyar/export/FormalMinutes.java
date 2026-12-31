package com.amirhossein.jalaseyar.export;

import com.amirhossein.jalaseyar.ai.Minutes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class FormalMinutes {
    public static final int WIDTH = 595, HEIGHT = 842;
    private static final int INK = 0xff142a41, TEAL = 0xff006b61, MUTED = 0xff485c70;
    private static final int PALE = 0xffedf6f5, LIGHT = 0xfff4f7fa, LINE = 0xffd6e1e7;
    private static final int LEFT = 38, RIGHT = 557, LIMIT = 778, LEADING = 21;
    private static final String[] TITLES = {"خلاصه و موضوعات جلسه", "مصوبات", "اقدامات و مسئولیت‌ها",
            "موارد باز و پیگیری‌های بعدی", "نکات مهم"};
    private static final int[] COLUMNS = {38, 138, 258, 524, 557};

    public interface Measure {
        float width(String text, int size, boolean bold);
    }

    public static final class Data {
        public String title = "", organization = "", reference = "", date = "", clock = "", duration = "";
        public String subject = "", location = "", people = "", chair = "", secretary = "";
        public final List<Minutes.Entry> entries = new ArrayList<>();
    }

    public static final class Mark {
        public final int x, y, width, height, color, size;
        public final boolean bold;
        public final String text;

        Mark(int x, int y, int width, int height, int color, int size, boolean bold, String text) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.color = color;
            this.size = size;
            this.bold = bold;
            this.text = text;
        }
    }

    private final List<List<Mark>> pages = new ArrayList<>();
    private final Data data;
    private final Measure measure;
    private List<Mark> page;
    private int y;

    private FormalMinutes(Data data, Measure measure) {
        this.data = data;
        this.measure = measure;
    }

    public static List<List<Mark>> plan(Data data, Measure measure) {
        return new FormalMinutes(data, measure).layout();
    }

    public static String digits(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            out.append(c >= '0' && c <= '9' ? (char) ('۰' + c - '0') : c);
        }
        return out.toString();
    }

    private void box(int x, int top, int width, int height, int color) {
        page.add(new Mark(x, top, width, height, color, 0, false, null));
    }

    private void text(int left, int top, int right, int size, boolean bold, int color, String value) {
        page.add(new Mark(left, top, right - left, 0, color, size, bold, value));
    }

    private List<String> wrap(String value, int width, int size, boolean bold) {
        List<String> result = new ArrayList<>();
        for (String paragraph : value.replace('\r', ' ').split("\n")) {
            String line = "";
            for (String word : paragraph.trim().split("\\s+")) {
                if (word.isEmpty()) continue;
                String next = line.isEmpty() ? word : line + " " + word;
                if (measure.width(next, size, bold) <= width - 4) {
                    line = next;
                    continue;
                }
                if (!line.isEmpty()) result.add(line);
                line = "";
                int start = 0;
                while (start < word.length()) {
                    int low = start, high = word.length();
                    while (low < high) {
                        int mid = low + (high - low + 1) / 2;
                        if (measure.width(word.substring(start, mid), size, bold) <= width - 4) low = mid;
                        else high = mid - 1;
                    }
                    if (low < word.length() && low > start && Character.isHighSurrogate(word.charAt(low - 1))) low--;
                    if (low == start) low = word.offsetByCodePoints(start, 1);
                    String part = word.substring(start, low);
                    if (low == word.length()) line = part;
                    else result.add(part);
                    start = low;
                }
            }
            if (!line.isEmpty()) result.add(line);
        }
        return result;
    }

    private void begin() {
        page = new ArrayList<>();
        pages.add(page);
        box(LEFT, 29, 519, 3, INK);
        box(476, 29, 81, 3, TEAL);
        text(300, 39, RIGHT, 19, true, INK, "صورت‌جلسه");
        text(LEFT, 42, 110, 11, true, TEAL, data.date);
        y = 74;
        if (pages.size() > 1 && !data.title.trim().isEmpty()) {
            String first = wrap(data.title, 519, 11, true).get(0);
            text(LEFT, y, RIGHT, 11, true, MUTED, first);
            y += 26;
        }
    }

    private void space(int height) {
        if (y + height > LIMIT) begin();
    }

    private void paragraph(String value, int size, boolean bold, int color) {
        for (String line : wrap(value, 519, size, bold)) {
            space(size + 11);
            text(LEFT, y, RIGHT, size, bold, color, line);
            y += size + 10;
        }
    }

    private void info(String label, String value) {
        if (value == null || value.trim().isEmpty()) return;
        List<String> lines = wrap(value, 402, 11, false);
        for (int i = 0; i < lines.size(); i++) {
            space(26);
            box(LEFT, y, 519, 25, LIGHT);
            box(457, y, 100, 25, PALE);
            if (i == 0) text(460, y + 3, 548, 11, true, TEAL, label);
            text(46, y + 3, 448, 11, false, INK, lines.get(i));
            y += 26;
        }
    }

    private void heading(int type, boolean continued) {
        y += 10;
        box(553, y + 3, 4, 17, TEAL);
        text(LEFT, y, 544, 13, true, INK, TITLES[type] + (continued ? " (ادامه)" : ""));
        y += 29;
    }

    private void item(int type, int number, String value) {
        List<String> lines = wrap(value, 484, 12, false);
        for (int i = 0; i < lines.size(); i++) {
            if (y + LEADING > LIMIT) {
                begin();
                heading(type, true);
            }
            if (i == 0) text(528, y, 555, 11, true, TEAL, digits(String.valueOf(number)));
            text(LEFT, y, 522, 12, false, INK, lines.get(i));
            y += LEADING;
        }
        y += 6;
    }

    private void tableHeader() {
        String[] headers = {"مهلت", "مسئول", "شرح اقدام", "ردیف"};
        box(LEFT, y, 519, 27, INK);
        for (int i = 0; i < 4; i++) {
            text(COLUMNS[i] + 3, y + 4, COLUMNS[i + 1] - 6, 10, true, 0xffffffff, headers[i]);
        }
        y += 27;
    }

    private void task(int number, Minutes.Entry entry) {
        List<List<String>> cells = new ArrayList<>();
        String[] values = {entry.due.isEmpty() ? "تعیین نشده" : entry.due,
                entry.owner.isEmpty() ? "تعیین نشده" : entry.owner, entry.text, digits(String.valueOf(number))};
        int height = 1;
        for (int i = 0; i < 4; i++) {
            List<String> lines = wrap(values[i], COLUMNS[i + 1] - COLUMNS[i] - 12, 11, false);
            cells.add(lines);
            height = Math.max(height, lines.size());
        }
        for (int row = 0; row < height;) {
            if (y + 32 > LIMIT || (row == 0 && number > 1 && height <= 27 && y + height * LEADING + 10 > LIMIT)) {
                begin();
                heading(Minutes.TASK, true);
                tableHeader();
            }
            int count = Math.min(height - row, (LIMIT - y - 10) / LEADING);
            int h = count * LEADING + 10;
            box(LEFT, y, 519, h, number % 2 == 0 ? LIGHT : 0xffffffff);
            for (int i = 0; i < 4; i++) {
                box(COLUMNS[i], y, 1, h, LINE);
                for (int k = row; k < Math.min(row + count, cells.get(i).size()); k++) {
                    text(COLUMNS[i] + 6, y + 4 + (k - row) * LEADING, COLUMNS[i + 1] - 6,
                            11, false, INK, cells.get(i).get(k));
                }
            }
            box(RIGHT - 1, y, 1, h, LINE);
            box(LEFT, y + h - 1, 519, 1, LINE);
            y += h;
            row += count;
        }
    }

    private void signatures() {
        String[] names = {data.secretary, data.chair};
        String[] roles = {"دبیر جلسه", "رئیس جلسه"};
        List<String> first = wrap(names[0], 240, 11, false);
        List<String> second = wrap(names[1], 240, 11, false);
        int lines = Math.max(first.size(), second.size());
        space(104 + lines * 19);
        y += 17;
        for (int i = 0; i < 2; i++) {
            int x = LEFT + i * 279;
            text(x, y, x + 240, 11, true, INK, roles[i]);
            List<String> list = i == 0 ? first : second;
            for (int k = 0; k < list.size(); k++) text(x, y + 20 + k * 19, x + 240, 11, false, INK, list.get(k));
            box(x, y + 68 + lines * 19, 240, 1, MUTED);
            text(x, y + 70 + lines * 19, x + 240, 9, false, MUTED, "امضا");
        }
    }

    private List<List<Mark>> layout() {
        begin();
        paragraph(data.organization, 12, true, TEAL);
        paragraph(data.title, 16, true, INK);
        y += 9;
        info("شماره", data.reference);
        info("زمان", "شروع ساعت " + data.clock + "     ·     مدت جلسه " + data.duration);
        info("محل برگزاری", data.location);
        info("موضوع", data.subject);
        info("حاضران", data.people);
        for (int type = 0; type < TITLES.length; type++) {
            int count = 0;
            for (Minutes.Entry entry : data.entries) {
                if (entry.type != type || entry.text.trim().isEmpty()) continue;
                if (count == 0) {
                    space(type == Minutes.TASK ? 100 : 66);
                    heading(type, false);
                    if (type == Minutes.TASK) tableHeader();
                }
                count++;
                if (type == Minutes.TASK) task(count, entry);
                else item(type, count, entry.text);
            }
        }
        signatures();
        for (int i = 0; i < pages.size(); i++) {
            page = pages.get(i);
            box(LEFT, 792, 519, 1, LINE);
            text(310, 800, RIGHT, 10, false, MUTED, digits(String.format(Locale.ROOT,
                    "صفحهٔ %d از %d", i + 1, pages.size())));
            text(LEFT, 800, 100, 10, true, TEAL, "JalaseYar");
        }
        return pages;
    }
}
