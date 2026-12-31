package com.amirhossein.jalaseyar.export;

import com.amirhossein.jalaseyar.ai.Minutes;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class FormalMinutesTest {
    private List<List<FormalMinutes.Mark>> layout(FormalMinutes.Data data) {
        return FormalMinutes.plan(data, (s, size, bold) -> s.length() * 6f);
    }

    @Test public void onePageIncludesAllSectionsAndSignatures() {
        FormalMinutes.Data data = new FormalMinutes.Data();
        data.title = "جلسهٔ فنی";
        data.reference = "الف/۹۸";
        data.chair = "رئیس";
        data.secretary = "دبیر";
        for (int i = 0; i < 5; i++) data.entries.add(new Minutes.Entry(i, -1, -1, "مورد " + i, "", ""));
        List<List<FormalMinutes.Mark>> pages = layout(data);
        assertEquals(1, pages.size());
        List<FormalMinutes.Mark> marks = pages.get(0);
        for (String label : new String[]{data.title, data.chair, data.secretary, data.reference, "صفحهٔ ۱ از ۱",
                "تعیین نشده", "مورد 0", "مورد 1", "مورد 2", "مورد 3", "مورد 4"}) {
            assertTrue(label, marks.stream().anyMatch(m -> label.equals(m.text)));
        }
        assertEquals("۱۴۰۵/۰۳/۲۰", FormalMinutes.digits("1405/03/20"));
    }

    @Test public void longTasksKeepAllRowsAndRepeatColumnHeadings() {
        FormalMinutes.Data data = new FormalMinutes.Data();
        data.title = "بررسی";
        for (int i = 1; i <= 75; i++) {
            data.entries.add(new Minutes.Entry(2, 0, 1, "اقدام " + i, "نام طولانی مسئول پروژه", "دوشنبه"));
        }
        List<List<FormalMinutes.Mark>> pages = layout(data);
        assertTrue(pages.size() >= 4);
        int count = 0;
        for (List<FormalMinutes.Mark> marks : pages) {
            int rows = (int) marks.stream().filter(m -> m.text != null && m.text.startsWith("اقدام ")).count();
            if (rows != 0) assertTrue(marks.stream().anyMatch(m -> "شرح اقدام".equals(m.text)));
            count += rows;
            for (FormalMinutes.Mark m : marks) {
                assertTrue(m.x >= 38 && m.x + m.width <= 557);
                assertTrue(m.y + m.height + m.size < 825);
            }
        }
        assertEquals(75, count);
    }

    @Test public void oversizedWordSplitsWithoutLosingTextOrBreakingEmoji() {
        FormalMinutes.Data data = new FormalMinutes.Data();
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < 1200; i++) word.append("ت📌");
        data.entries.add(new Minutes.Entry(2, -1, -1, word.toString(), "", ""));
        StringBuilder output = new StringBuilder();
        for (List<FormalMinutes.Mark> page : layout(data)) {
            for (FormalMinutes.Mark m : page) {
                if (m.text == null || m.x != 264) continue;
                assertFalse(Character.isHighSurrogate(m.text.charAt(m.text.length() - 1)));
                output.append(m.text);
            }
        }
        assertEquals(word.toString(), output.toString());
    }
}
