package org.example.profiler.ui;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;

import java.util.Arrays;
import java.util.List;

public class MenuScreen implements ScreenView {

    private final Screen screen;
    private final String pid;
    private final String displayName;

    private final List<String> options = Arrays.asList(
            "1. Dashboard (General Info)",
            "2. Real-time Graphs (Visual)",
            "3. Threads (Manage & Monitor)",
            "4. Memory (Pools & Details)",
            "5. CPU Profiler (Sampling Tree)",
            "6. JDBC Monitor (SQL Stats)",   // <--- Новое
            "7. Heap Histogram (Top Classes)",
            "8. JMX MBean Browser (Edit)", // <--- Новое
            "9. Back to Process List"
    );
    private int selectedIndex = 0;

    public MenuScreen(Screen screen, String pid, String displayName) {
        this.screen = screen;
        this.pid = pid;
        this.displayName = displayName;
    }

    @Override
    public void show() throws Exception {
        while (true) {
            screen.clear();
            TextGraphics tg = screen.newTextGraphics();

            tg.putString(2, 1, "Connected to: " + displayName + " (PID: " + pid + ")");
            tg.putString(2, 2, "Select functionality:");

            for (int i = 0; i < options.size(); i++) {
                if (i == selectedIndex) {
                    tg.setBackgroundColor(TextColor.ANSI.BLUE);
                    tg.setForegroundColor(TextColor.ANSI.WHITE);
                    tg.putString(4, 4 + i, options.get(i));
                } else {
                    tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
                    tg.setForegroundColor(TextColor.ANSI.GREEN);
                    tg.putString(4, 4 + i, options.get(i));
                }
            }
            tg.setBackgroundColor(TextColor.ANSI.DEFAULT);

            screen.refresh();

            KeyStroke key = screen.readInput();

            if (key.getKeyType() == KeyType.ArrowDown && selectedIndex < options.size() - 1) {
                selectedIndex++;
            } else if (key.getKeyType() == KeyType.ArrowUp && selectedIndex > 0) {
                selectedIndex--;
            } else if (key.getKeyType() == KeyType.Enter) {
                handleSelection();
            } else if (key.getKeyType() == KeyType.Escape) {
                return;
            }
        }
    }

    private void handleSelection() throws Exception {
        switch (selectedIndex) {
            case 0 -> new DashboardScreen(screen, pid, displayName).show();
            case 1 -> new GraphsScreen(screen, pid).show(); // <--- Новый экран
            case 2 -> new ThreadsScreen(screen, pid).show();
            case 3 -> new MemoryScreen(screen, pid).show();
            case 4 -> new CpuProfilerScreen(screen, pid).show();
            case 5 -> new JdbcProfilerScreen(screen, pid).show();
            case 6 -> new HeapHistogramScreen(screen, pid).show();
            case 7 -> new MBeansBrowserScreen(screen, pid).show();
            case 8 -> { /* Exit */ }
        }
        // После возврата из под-экрана экран меню перерисуется
    }
}