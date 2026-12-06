package com.kadri.m3uchecker;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.TextView;

import com.kadri.m3uchecker.core.CheckResult;
import com.kadri.m3uchecker.core.M3uEntry;
import com.kadri.m3uchecker.core.StreamStatus;

/** تعبئة عنصر نتيجة واحد داخل حاوية قابلة للتمرير (بدلاً من ListView). */
public final class StreamAdapter {

    private StreamAdapter() { }

    public static void bind(Context context, View view, MainActivity.Row row) {
        M3uEntry entry = row.entry;
        CheckResult result = row.result;

        TextView title = view.findViewById(R.id.tvTitle);
        TextView url = view.findViewById(R.id.tvUrl);
        TextView status = view.findViewById(R.id.tvStatus);
        TextView chip = view.findViewById(R.id.tvChip);
        View dot = view.findViewById(R.id.statusDot);

        String displayTitle = !entry.getTitle().isEmpty() ? entry.getTitle()
                : (!entry.getTvgName().isEmpty() ? entry.getTvgName() : entry.getUrl());
        title.setText(displayTitle);
        url.setText(entry.getUrl());

        int color; int bg; String statusText; String chipText;

        if (result == null) {
            color = context.getColor(R.color.status_pending);
            bg = context.getColor(R.color.status_pending_bg);
            chipText = context.getString(R.string.status_pending);
            statusText = chipText;
        } else {
            StreamStatus s = result.getStatus();
            StringBuilder sb = new StringBuilder();
            if (s == StreamStatus.WORKING) {
                color = context.getColor(R.color.status_working);
                bg = context.getColor(R.color.status_working_bg);
                chipText = context.getString(R.string.status_working);
            } else if (s == StreamStatus.BROKEN) {
                color = context.getColor(R.color.status_broken);
                bg = context.getColor(R.color.status_broken_bg);
                chipText = context.getString(R.string.status_broken);
            } else {
                color = context.getColor(R.color.status_unsupported);
                bg = context.getColor(R.color.status_unsupported_bg);
                chipText = context.getString(R.string.status_unsupported);
            }
            sb.append(chipText);
            if (result.getHttpCode() > 0) sb.append(" • ").append(result.getHttpCode());
            sb.append(" • ").append(result.getElapsedMillis()).append(" ms");
            if (!result.getMessage().isEmpty()) sb.append("\n").append(result.getMessage());
            statusText = sb.toString();
        }

        chip.setText(chipText);
        chip.setBackgroundTintList(ColorStateList.valueOf(bg));
        chip.setTextColor(color);
        dot.setBackgroundColor(color);
        status.setText(statusText);
    }
}
