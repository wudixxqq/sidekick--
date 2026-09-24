package io.github.lqb9.sidekicktool.hook;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.lqb9.sidekicktool.BuildConfig;

/**
 * Draws the diagnostic centre.
 *
 * <p>Same data as the exported text, laid out the way the rest of the module's UI is:
 * a status card that answers "is this healthy" at a glance, one card per section, and a
 * chip on every row that carries a verdict. The previous version printed the whole
 * report into a monospace block, which is fine for a file and unpleasant on a phone —
 * the eye has to re-parse a wall of text to find the one line that says something is
 * wrong.</p>
 *
 * <p>Everything here is a view the module creates in its own dialog window; nothing is
 * read from or written to the target's view tree.</p>
 */
final class DiagnosticCenterView {

    private static final int TITLE_COLOR = Color.rgb(32, 33, 36);
    private static final int SUMMARY_COLOR = Color.rgb(117, 117, 117);
    private static final int ACCENT_COLOR = Color.rgb(63, 81, 181);
    private static final int CARD_COLOR = Color.WHITE;
    private static final int CARD_BORDER_COLOR = Color.rgb(228, 231, 239);
    private static final int LOG_BACKGROUND_COLOR = Color.rgb(247, 248, 250);
    private static final int LOG_TEXT_COLOR = Color.rgb(60, 64, 72);

    private DiagnosticCenterView() {
    }

    static View build(Context context, DiagnosticSummary summary) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 2), dp(context, 2), dp(context, 2), dp(context, 2));

        if (!summary.available()) {
            LinearLayout card = card(context);
            card.addView(body(context, summary.message(), 14, SUMMARY_COLOR));
            root.addView(card);
            return root;
        }

        root.addView(header(context, summary));
        root.addView(statusCard(context, summary));
        for (DiagnosticSummary.Section section : summary.sections()) {
            root.addView(sectionCard(context, section));
        }
        root.addView(logCard(context, summary));
        return root;
    }

    private static View header(Context context, DiagnosticSummary summary) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(context, 6), dp(context, 4), dp(context, 4), dp(context, 8));

        TextView title = body(context, "诊断中心", 22, TITLE_COLOR);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        row.addView(title, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView version = chip(
                context,
                "V" + BuildConfig.VERSION_NAME,
                DiagnosticSummary.Level.INFO);
        row.addView(version);
        return row;
    }

    /**
     * The one card that should be readable without scrolling: whether the module is
     * healthy, whether the coordinates agree, and the three counters behind that
     * verdict.
     */
    private static View statusCard(Context context, DiagnosticSummary summary) {
        LinearLayout card = card(context);

        LinearLayout headline = new LinearLayout(context);
        headline.setOrientation(LinearLayout.HORIZONTAL);
        headline.setGravity(Gravity.CENTER_VERTICAL);

        TextView dot = body(context, "●", 12,
                levelColor(summary.statusLevel()));
        dot.setPadding(0, 0, dp(context, 6), 0);
        headline.addView(dot);

        TextView status = body(context, summary.status(), 18, levelColor(summary.statusLevel()));
        status.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        headline.addView(status, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        headline.addView(chip(
                context,
                summary.consistency().label(),
                summary.consistency().level()));
        card.addView(headline);

        card.addView(body(
                context,
                "Hook " + summary.actualHooks() + "/" + summary.expectedHooks()
                        + "　解析 " + summary.resolvedFeatures()
                        + "　耗时 " + summary.durationMs() + " ms",
                13,
                SUMMARY_COLOR));

        String target = "企业微信 " + summary.targetVersionName()
                + " (" + summary.targetVersionCode() + ")";
        if (!summary.fingerprint().isEmpty()) {
            target += "　APK " + summary.fingerprint();
        }
        card.addView(body(context, target, 12, SUMMARY_COLOR));

        if (summary.fatalError() != null) {
            card.addView(body(
                    context, "失败原因：" + summary.fatalError(), 12, levelColor(
                            DiagnosticSummary.Level.BAD)));
        }
        return card;
    }

    private static View sectionCard(Context context, DiagnosticSummary.Section section) {
        LinearLayout card = card(context);
        TextView title = body(context, section.title(), 15, ACCENT_COLOR);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        LinearLayout.LayoutParams titleParams = matchWidth();
        titleParams.bottomMargin = dp(context, 2);
        card.addView(title, titleParams);

        for (DiagnosticSummary.Row row : section.rows()) {
            card.addView(row(context, row));
        }
        return card;
    }

    private static View row(Context context, DiagnosticSummary.Row row) {
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.VERTICAL);
        line.setPadding(0, dp(context, 3), 0, dp(context, 3));

        LinearLayout top = new LinearLayout(context);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView label = body(context, row.label(), 14, TITLE_COLOR);
        top.addView(label);
        if (row.note() != null) {
            // Beside the name rather than under it: a second line per row doubles the
            // height of the longest card in the panel for one short number.
            TextView note = body(context, row.note(), 12, SUMMARY_COLOR);
            note.setPadding(dp(context, 8), 0, 0, 0);
            top.addView(note);
        }
        top.addView(new View(context), new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (row.chip()) {
            top.addView(chip(context, row.value(), row.level()));
        } else {
            TextView value = body(context, row.value(), 14, levelColor(row.level()));
            value.setGravity(Gravity.END);
            top.addView(value);
        }
        line.addView(top);

        if (row.detail() != null) {
            TextView detail = body(context, row.detail(), 12, SUMMARY_COLOR);
            detail.setPadding(0, dp(context, 2), 0, 0);
            line.addView(detail);
        }
        return line;
    }

    private static View logCard(Context context, DiagnosticSummary summary) {
        LinearLayout card = card(context);
        TextView title = body(context, "最近诊断日志", 15, ACCENT_COLOR);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        card.addView(title);

        if (summary.logLines().isEmpty()) {
            card.addView(body(context, "（暂无）", 12, SUMMARY_COLOR));
            return card;
        }
        if (summary.logTrimNote() != null) {
            card.addView(body(context, "（" + summary.logTrimNote() + "）", 11, SUMMARY_COLOR));
        }

        TextView log = body(context, String.join("\n", summary.logLines()), 11, LOG_TEXT_COLOR);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextIsSelectable(true);
        log.setPadding(
                dp(context, 9), dp(context, 8), dp(context, 9), dp(context, 8));
        log.setBackground(rounded(LOG_BACKGROUND_COLOR, 10, 0));
        LinearLayout.LayoutParams logParams = matchWidth();
        logParams.topMargin = dp(context, 6);
        card.addView(log, logParams);
        return card;
    }

    private static TextView chip(
            Context context, String text, DiagnosticSummary.Level level) {
        TextView chip = body(context, text, 12, levelColor(level));
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(
                dp(context, 9), dp(context, 4), dp(context, 9), dp(context, 4));
        chip.setBackground(rounded(levelBackground(level), 20, 0));
        return chip;
    }

    private static LinearLayout card(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(
                dp(context, 13), dp(context, 11), dp(context, 13), dp(context, 11));
        card.setBackground(rounded(CARD_COLOR, 12, CARD_BORDER_COLOR));
        LinearLayout.LayoutParams params = matchWidth();
        params.bottomMargin = dp(context, 9);
        card.setLayoutParams(params);
        return card;
    }

    private static TextView body(Context context, String text, int sizeSp, int color) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        return view;
    }

    private static GradientDrawable rounded(int color, int radiusDp, int strokeColor) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(radiusDp);
        if (strokeColor != 0) {
            background.setStroke(1, strokeColor);
        }
        return background;
    }

    private static LinearLayout.LayoutParams matchWidth() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private static int levelColor(DiagnosticSummary.Level level) {
        switch (level) {
            case OK:
                return Color.rgb(24, 102, 66);
            case WARN:
                return Color.rgb(120, 72, 10);
            case BAD:
                return Color.rgb(150, 40, 40);
            case INFO:
                return ACCENT_COLOR;
            default:
                return SUMMARY_COLOR;
        }
    }

    private static int levelBackground(DiagnosticSummary.Level level) {
        switch (level) {
            case OK:
                return Color.rgb(226, 245, 235);
            case WARN:
                return Color.rgb(255, 243, 224);
            case BAD:
                return Color.rgb(253, 235, 235);
            case INFO:
                return Color.rgb(231, 234, 249);
            default:
                return Color.rgb(240, 241, 245);
        }
    }

    private static int dp(Context context, int value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }
}
