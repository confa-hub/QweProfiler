package org.example.profiler.ui;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import org.example.profiler.core.JvmConnector;

import javax.management.MBeanServerConnection;
import javax.management.remote.JMXConnector;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.util.ArrayList;
import java.util.List;

public class MemoryScreen implements ScreenView {

    private final Screen screen;
    private final String pid;

    public MemoryScreen(Screen screen, String pid) {
        this.screen = screen;
        this.pid = pid;
    }

    @Override
    public void show() throws Exception {
        try (JMXConnector connector = JvmConnector.connect(pid)) {
            MBeanServerConnection mbsc = connector.getMBeanServerConnection();

            // Получаем прокси для всех пулов памяти
            // Обрати внимание: мы используем generic метод JMX для получения списка
            List<MemoryPoolMXBean> pools = new ArrayList<>();
            // В реальном проекте лучше это делать через Factory, но для UI сойдет
            for (Object obj : ManagementFactory.getPlatformMXBeans(mbsc, MemoryPoolMXBean.class)) {
                pools.add((MemoryPoolMXBean) obj);
            }

            boolean running = true;
            while (running) {
                screen.clear();
                TextGraphics tg = screen.newTextGraphics();
                tg.putString(2, 1, "MEMORY DETAILS (Detailed Pools)");

                int row = 3;

                // Разделяем Heap и Non-Heap
                tg.putString(2, row++, "--- HEAP MEMORY ---");
                for (MemoryPoolMXBean pool : pools) {
                    if (pool.getType() == MemoryType.HEAP) {
                        drawPoolRow(tg, pool, row++);
                        row++; // Extra space for bar
                    }
                }

                row++;
                tg.putString(2, row++, "--- NON-HEAP (Metaspace, Code Cache) ---");
                for (MemoryPoolMXBean pool : pools) {
                    if (pool.getType() == MemoryType.NON_HEAP) {
                        drawPoolRow(tg, pool, row++);
                        row++;
                    }
                }

                tg.putString(2, row + 2, "[Esc] Back");
                screen.refresh();

                KeyStroke key = screen.pollInput();
                if (key != null && (key.getKeyType() == KeyType.Escape || (key.getCharacter() != null && key.getCharacter() == 'q'))) {
                    running = false;
                }
                Thread.sleep(500);
            }
        }
    }

    private void drawPoolRow(TextGraphics tg, MemoryPoolMXBean pool, int row) {
        try {
            String name = pool.getName();
            MemoryUsage usage = pool.getUsage();
            if (usage == null) return;

            long usedMb = usage.getUsed() / 1024 / 1024;
            long maxMb = usage.getMax() / 1024 / 1024;

            // Если max == -1 (не определен, например для Metaspace), берем commited
            if (maxMb < 0) maxMb = usage.getCommitted() / 1024 / 1024;

            String text = String.format("%-25s : %4d MB / %4d MB", name, usedMb, maxMb);
            tg.putString(4, row, text);

            // Bar
            double pct = (maxMb > 0) ? (double) usedMb / maxMb : 0;
            drawProgressBar(tg, 45, row, 20, pct);

        } catch (Exception e) {
            // ignore
        }
    }

    private void drawProgressBar(TextGraphics tg, int x, int y, int width, double percent) {
        tg.putString(x, y, "[");
        int filled = (int) (width * percent);
        for (int i = 0; i < width; i++) {
            if (i < filled) {
                tg.setBackgroundColor(percent > 0.85 ? TextColor.ANSI.RED : TextColor.ANSI.CYAN);
                tg.putString(x + 1 + i, y, " ");
            } else {
                tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
                tg.putString(x + 1 + i, y, ".");
            }
        }
        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
        tg.putString(x + width + 1, y, "]");
    }
}
