package com.amirhossein.jalaseyar.ai;

import java.util.Collection;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class PersianEvidence {
    private static final Pattern UNRESOLVED = Pattern.compile(
            "مشخص نیست|نامشخص|حل نشده|باز مانده|تعیین نشده|معلوم نیست|موکول شد|در انتظار|به نتیجه نرسید");
    private static final Pattern DECIDED = Pattern.compile(
            "تصویب شد|تصمیم گرفتیم|تصمیم نهایی|تصمیم گرفته شد|توافق کردیم|مقرر شد|تأیید شد|تایید شد|قطعی شد|تصمیم بر این شد|قرار شد|به تصویب رسید|جمع‌بندی شد|موافقت شد|نهایی شد|تصمیم این شد");
    private static final Pattern ASSIGNED = Pattern.compile(
            "موظف|مسئولیت|متعهد|عهده|باید|لطفاً|لطفا|انجام می‌دهم|پیگیری می‌کنم|تهیه کند|ارسال کند|آماده کند|تحویل دهد");
    private static final Pattern DEADLINE = Pattern.compile(
            "(?<![\\p{L}\\p{N}])تا (?:روز )?(?:(?:یک|دو|سه|چهار|پنج)[ ‌]?شنبه|شنبه|جمعه|فردا|امشب|پایان هفته|آخر هفته|پایان ماه|هفته آینده|هفتهٔ آینده)(?![\\p{L}\\p{N}])");

    private PersianEvidence() {}

    static boolean unresolved(String text) {
        return UNRESOLVED.matcher(text).find();
    }

    static boolean decision(String text) {
        return DECIDED.matcher(text).find() && !text.contains("پیشنهاد می") && !text.contains("نشده") && !text.contains("نشد")
                && !text.contains("تصمیم نهایی نگرفت") && !text.contains("تصمیم نهایی نیست")
                && !text.contains("؟") && !text.contains("?");
    }

    static boolean assignment(String text) {
        return ASSIGNED.matcher(text).find() && !text.contains("پیشنهاد")
                && !text.contains("نباید") && !text.contains("؟") && !text.contains("?");
    }

    static String deadline(String text) {
        Matcher matcher = DEADLINE.matcher(text);
        return matcher.find() ? matcher.group() : "";
    }

    static String owner(String text, Collection<String> names) {
        int pos = text.indexOf(" باید ");
        if (pos < 1) return "";
        String before = text.substring(0, pos).trim();
        String found = "";
        for (String name : names) {
            String full = Transcript.clean(name);
            String first = full.split(" ", 2)[0];
            if (before.equals(full) || before.endsWith(" " + full)) return full;
            if (before.equals(first) || before.endsWith(" " + first)) {
                if (!found.isEmpty()) return "";
                found = first;
            }
        }
        return found;
    }
}
