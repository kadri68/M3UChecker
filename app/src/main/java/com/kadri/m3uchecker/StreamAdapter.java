package com.kadri.m3uchecker;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import com.kadri.m3uchecker.core.CheckResult;
import com.kadri.m3uchecker.core.M3uEntry;
import com.kadri.m3uchecker.core.StreamStatus;

import java.util.List;

/** محوّل قائمة النتائج بتصميم بطاقات وشارة حالة ملوّنة. */
public class StreamAdapter extends BaseAdapter {

    private final Context context;
    private final List<MainActivity.Row> rows;
    private final LayoutInflater inflater;

    public StreamAdapter(Context context, List<MainActivity.Row> rows) {
        this.context = context;
        this.rows = rows;
        this.inflater = LayoutInflater.from(context);
    }

    @Override public int getCount() { return rows.size(); }
    @Override public Object getItem(int position) { return rows.get(position); }
    @Override public long getItemId(int position) { return position; }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View view = convertView;
        if (view == null) view = inflater.inflate(R.layout.item_stream, parent, false);

        MainActivity.Row row = rows.get(position);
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

        int color;
        int bg;
        String statusText;

        if (result == null) {
            color = context.getColor(R.color.status_pending);
            bg = context.getColor(R.color.status_pending_bg);
            statusText = context.getString(R.string.status_pending);
            chip.setText(statusText);
        } else {
            StreamStatus s = result.getStatus();
            StringBuilder sb = new StringBuilder();
            if (s == StreamStatus.WORKING) {
                color = context.getColor(R.color.status_working);
                bg = context.getColor(R.color.status_working_bg);
                statusText = context.getString(R.string.status_working);
            } else if (s == StreamStatus.BROKEN) {
                color = context.getColor(R.color.status_broken);
                bg = context.getColor(R.color.status_broken_bg);
                statusText = context.getString(R.string.status_broken);
            } else {
                color = context.getColor(R.color.status_unsupported);
                bg = context.getColor(R.color.status_unsupported_bg);
                statusText = context.getString(R.string.status_unsupported);
            }
            chip.setText(statusText);
            sb.append(statusText);
            if (result.getHttpCode() > 0) sb.append(" • ").append(result.getHttpCode());
            sb.append(" • ").append(result.getElapsedMillis()).append(" ms");
            if (!result.getMessage().isEmpty()) sb.append("\n").append(result.getMessage());
            statusText = sb.toString();
        }

        chip.setBackgroundTintList(ColorStateList.valueOf(bg));
        chip.setTextColor(color);
        dot.setBackgroundColor(color);
        status.setText(statusText);
        return view;
    }
}
