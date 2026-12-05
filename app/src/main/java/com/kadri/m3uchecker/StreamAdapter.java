package com.kadri.m3uchecker;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import com.kadri.m3uchecker.core.CheckResult;
import com.kadri.m3uchecker.core.M3uEntry;
import com.kadri.m3uchecker.core.StreamStatus;

import java.util.List;

/** محوّل قائمة يعرض العنصر مع حالة الفحص ورمز الحالة والوقت. */
public class StreamAdapter extends BaseAdapter {

    private static final int COLOR_PENDING = 0xFF9E9E9E;
    private static final int COLOR_WORKING = 0xFF2E7D32;
    private static final int COLOR_BROKEN = 0xFFC62828;
    private static final int COLOR_UNSUPPORTED = 0xFFEF6C00;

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
        if (view == null) {
            view = inflater.inflate(R.layout.item_stream, parent, false);
        }

        MainActivity.Row row = rows.get(position);
        M3uEntry entry = row.entry;
        CheckResult result = row.result;

        TextView title = view.findViewById(R.id.tvTitle);
        TextView url = view.findViewById(R.id.tvUrl);
        TextView status = view.findViewById(R.id.tvStatus);
        View dot = view.findViewById(R.id.statusDot);

        String displayTitle = !entry.getTitle().isEmpty() ? entry.getTitle()
                : (!entry.getTvgName().isEmpty() ? entry.getTvgName() : context.getString(R.string.status_pending));
        title.setText(displayTitle);
        url.setText(entry.getUrl());

        int color;
        String statusText;
        if (result == null) {
            color = COLOR_PENDING;
            statusText = context.getString(R.string.status_pending);
        } else {
            StreamStatus s = result.getStatus();
            if (s == StreamStatus.WORKING) {
                color = COLOR_WORKING;
                statusText = context.getString(R.string.status_working);
            } else if (s == StreamStatus.BROKEN) {
                color = COLOR_BROKEN;
                statusText = context.getString(R.string.status_broken);
            } else {
                color = COLOR_UNSUPPORTED;
                statusText = context.getString(R.string.status_unsupported);
            }
            StringBuilder sb = new StringBuilder(statusText);
            if (result.getHttpCode() > 0) sb.append(" • ").append(result.getHttpCode());
            sb.append(" • ").append(result.getElapsedMillis()).append(" ms");
            if (!result.getMessage().isEmpty()) sb.append("\n").append(result.getMessage());
            statusText = sb.toString();
        }

        dot.setBackgroundColor(color);
        status.setText(statusText);
        return view;
    }
}
