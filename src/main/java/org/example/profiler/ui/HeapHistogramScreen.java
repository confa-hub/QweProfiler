package org.example.profiler.ui;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import org.example.profiler.core.AttachService;

import java.util.List;

public class HeapHistogramScreen implements ScreenView {

    private final Screen screen;
    private final String pid;
    private int scrollOffset = 0;

    public HeapHistogramScreen(Screen screen, String pid) {
        this.screen = screen;
        this.pid = pid;
    }

    @Override
    public void show() throws Exception {
        // Загружаем данные один раз при входе (операция тяжелая)
        screen.clear();
        screen.newTextGraphics().putString(2, 2, "Loading Heap Histogram... Please wait...");
        screen.refresh();

        List<AttachService.ClassRecord> records;
        try {
            records = AttachService.getHeapHistogram(pid);
        } catch (Exception e) {
            new TextViewerScreen(screen, "Error", List.of(e.toString())).show();
            return;
        }

        while (true) {
            screen.clear();
            TextGraphics tg = screen.newTextGraphics();

            tg.putString(1, 1, "HEAP HISTOGRAM (Top classes by memory usage)");
            tg.putString(1, 2, "Total Classes: " + records.size());

            tg.setBackgroundColor(TextColor.ANSI.BLUE);
            tg.setForegroundColor(TextColor.ANSI.WHITE);
            tg.putString(1, 4, String.format("%-5s %-12s %-15s %s", "Rank", "Instances", "Bytes", "Class Name"));
            tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
            tg.setForegroundColor(TextColor.ANSI.DEFAULT);

            int maxRows = screen.getTerminalSize().getRows() - 6;

            for (int i = 0; i < maxRows; i++) {
                int index = scrollOffset + i;
                if (index >= records.size()) break;

                AttachService.ClassRecord r = records.get(index);

                String line = String.format("%-5d %-12d %-15d %s",
                        r.rank(), r.instances(), r.bytes(), r.className());

                tg.putString(1, 5 + i, line);
            }

            tg.putString(1, screen.getTerminalSize().getRows() - 1, "[Esc] Back  [Arrows] Scroll");

            screen.refresh();

            KeyStroke key = screen.readInput();
            if (key.getKeyType() == KeyType.Escape) {
                break;
            } else if (key.getKeyType() == KeyType.ArrowDown) {
                if (scrollOffset < records.size() - maxRows) scrollOffset++;
            } else if (key.getKeyType() == KeyType.ArrowUp) {
                if (scrollOffset > 0) scrollOffset--;
            }
        }
    }
}