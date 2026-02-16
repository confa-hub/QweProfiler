package org.example.profiler.ui.screen;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import org.example.profiler.core.JvmConnector;
import org.example.profiler.core.MetricsCollector;
import org.example.profiler.model.JvmSnapshot;

import javax.management.MBeanServerConnection;
import javax.management.remote.JMXConnector;
import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;
import java.util.List;

public class DashboardScreen {

    private final Screen screen;
    private final String pid;
    private final String name;
    private int selectedArgIndex = 0;
    private int argScrollOffset = 0;

    public DashboardScreen(Screen screen, String pid, String name) {
        this.screen = screen;
        this.pid = pid;
        this.name = name;
    }

    public void show() {
        try (JMXConnector connector = JvmConnector.connect(pid)) {
            MBeanServerConnection mbsc = connector.getMBeanServerConnection();
            MetricsCollector collector = new MetricsCollector(mbsc);
            RuntimeMXBean runtimeBean = ManagementFactory.newPlatformMXBeanProxy(
                    mbsc, ManagementFactory.RUNTIME_MXBEAN_NAME, RuntimeMXBean.class);

            List<String> jvmArgs = runtimeBean.getInputArguments();

            JvmSnapshot snapshot = collector.capture(); // Первый сбор данных
            boolean running = true;
            long lastDataUpdate = System.currentTimeMillis();

            while (running) {
                // 1. Мгновенная отрисовка (рисуем то, что есть в памяти)
                draw(snapshot, runtimeBean, jvmArgs);
                screen.refresh();

                // 2. Быстрый цикл опроса ввода (на 1 секунду)
                long waitStart = System.currentTimeMillis();
                while (System.currentTimeMillis() - waitStart < 1000) {
                    KeyStroke key = screen.pollInput(); // Опрашиваем мгновенно

                    if (key != null) {
                        if (key.getKeyType() == KeyType.Escape || (key.getCharacter() != null && key.getCharacter() == 'q')) {
                            running = false;
                            break;
                        }

                        // Обработка стрелок
                        boolean selectionChanged = false;
                        int visibleRows = screen.getTerminalSize().getRows() - 15;

                        if (key.getKeyType() == KeyType.ArrowDown) {
                            if (selectedArgIndex < jvmArgs.size() - 1) {
                                selectedArgIndex++;
                                if (selectedArgIndex >= argScrollOffset + visibleRows) argScrollOffset++;
                                selectionChanged = true;
                            }
                        } else if (key.getKeyType() == KeyType.ArrowUp) {
                            if (selectedArgIndex > 0) {
                                selectedArgIndex--;
                                if (selectedArgIndex < argScrollOffset) argScrollOffset--;
                                selectionChanged = true;
                            }
                        }

                        // Todo ГЛАВНЫЙ СЕКРЕТ: Если нажали кнопку, перерисовываем экран СРАЗУ
                        if (selectionChanged) {
                            draw(snapshot, runtimeBean, jvmArgs);
                            screen.refresh();
                        }
                    }
                    Thread.sleep(10); // Опрос каждые 10мс — это очень быстро для глаза
                }

                if (!running) break;

                // 3. Обновляем тяжелые данные только раз в секунду
                snapshot = collector.capture();
            }
        } catch (Exception e) {
            showError(e.getMessage());
        }
    }

    private void draw(JvmSnapshot data, RuntimeMXBean runtime, List<String> args) {
        screen.clear();
        TextGraphics tg = screen.newTextGraphics();
        int height = screen.getTerminalSize().getRows();
        int width = screen.getTerminalSize().getColumns();

        // --- HEADER (Строки 1-2) ---
        tg.setForegroundColor(TextColor.ANSI.CYAN);
        tg.putString(1, 1, "Monitoring: " + name + " (PID: " + pid + ")");
        tg.setForegroundColor(TextColor.ANSI.DEFAULT);
        tg.putString(1, 2, "=".repeat(width - 2));

        // --- ЛЕВАЯ КОЛОНКА: МЕТРИКИ (Строки 4-8) ---
        tg.putString(1, 4, String.format("Uptime:   %d s", data.uptimeMillis() / 1000));
        tg.putString(1, 5, String.format("Threads:  %d (Daemon: %d)", data.threadCount(), data.daemonThreadCount()));

        String cpuText = String.format("CPU Load: %.2f %%", data.processCpuLoad() * 100);
        if (data.processCpuLoad() > 0.8) tg.setForegroundColor(TextColor.ANSI.RED);
        tg.putString(1, 6, cpuText);
        tg.setForegroundColor(TextColor.ANSI.DEFAULT);

        long heapUsed = data.heap().getUsed() / 1024 / 1024;
        long heapMax = data.heap().getMax() / 1024 / 1024;
        tg.putString(1, 8, String.format("Heap:     %dMB / %dMB", heapUsed, heapMax));
        drawProgressBar(tg, 1, 9, 30, (double)heapUsed / heapMax);

        // --- ПРАВАЯ КОЛОНКА: GARBAGE COLLECTORS (Строки 4+) ---
        int gcStartX = 45; // Сдвигаем вправо
        tg.setForegroundColor(TextColor.ANSI.GREEN);
        tg.putString(gcStartX, 4, "Garbage Collectors:");
        tg.setForegroundColor(TextColor.ANSI.DEFAULT);

        int gcRow = 5;
        if (data.gcStats() != null) {
            for (var entry : data.gcStats().entrySet()) {
                // Ограничиваем вывод, чтобы не налезть на аргументы
                if (gcRow > 9) break;
                String gcInfo = String.format("- %s: %d / %dms",
                        entry.getKey(), entry.getValue().getCollections(), entry.getValue().getTotalTimeMillis());
                tg.putString(gcStartX, gcRow++, gcInfo);
            }
        }

        // --- НИЖНЯЯ ПАНЕЛЬ: VM OPTIONS (Строка 11+) ---
        int argStartRow = 11;
        int visibleArgRows = height - argStartRow - 3;

        tg.setForegroundColor(TextColor.ANSI.YELLOW);
        tg.putString(1, argStartRow - 1, "JVM Launch Arguments (Arrows to scroll):");
        tg.setForegroundColor(TextColor.ANSI.DEFAULT);
        tg.putString(1, argStartRow, "-".repeat(width - 2));

        for (int i = 0; i < visibleArgRows; i++) {
            int currentIdx = i + argScrollOffset;
            if (currentIdx >= args.size()) break;

            String arg = args.get(currentIdx);
            boolean isSelected = (currentIdx == selectedArgIndex);

            if (isSelected) {
                tg.setBackgroundColor(TextColor.ANSI.WHITE);
                tg.setForegroundColor(TextColor.ANSI.BLACK);
            } else {
                tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
                if (arg.contains("-Xmx") || arg.contains("-Xms")) {
                    tg.setForegroundColor(TextColor.ANSI.RED);
                } else {
                    tg.setForegroundColor(TextColor.ANSI.DEFAULT);
                }
            }

            String displayLine = " » " + arg;
            // Обрезаем, если строка слишком длинная
            if (displayLine.length() > width - 4) displayLine = displayLine.substring(0, width - 7) + "...";
            tg.putString(1, argStartRow + 1 + i, String.format("%-" + (width - 2) + "s", displayLine));

            tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
            tg.setForegroundColor(TextColor.ANSI.DEFAULT);
        }

        // --- FOOTER (Строки height-2, height-1) ---
        tg.setForegroundColor(TextColor.ANSI.WHITE);
        String vmInfo = "VM: " + runtime.getVmName() + " (" + runtime.getSpecVersion() + ")";
        tg.putString(1, height - 2, vmInfo);

        tg.setForegroundColor(TextColor.ANSI.YELLOW);
        tg.putString(1, height - 1, "[Arrows] Scroll Args  [Q/ESC] Back");
    }

    private void drawProgressBar(TextGraphics tg, int x, int y, int width, double percent) {
        tg.putString(x, y, "[");
        int filled = (int) (width * Math.min(1.0, percent));
        for (int i = 0; i < width; i++) {
            if (i < filled) {
                tg.setForegroundColor(TextColor.ANSI.GREEN);
                tg.putString(x + 1 + i, y, "#");
            } else {
                tg.setForegroundColor(TextColor.ANSI.DEFAULT);
                tg.putString(x + 1 + i, y, " ");
            }
        }
        tg.setForegroundColor(TextColor.ANSI.DEFAULT);
        tg.putString(x + width + 1, y, "]");
    }

    private void showError(String msg) {
        try {
            screen.clear();
            screen.newTextGraphics().putString(1, 1, "Connection Error: " + msg);
            screen.refresh();
            Thread.sleep(2000);
        } catch (Exception ignored) {}
    }
}