package org.example.profiler.ui;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import org.example.profiler.core.JvmConnector;
import org.example.profiler.core.MetricsCollector;
import org.example.profiler.model.JvmSnapshot;
import org.example.profiler.model.ThreadMetric;

import javax.management.remote.JMXConnector;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class ThreadsScreen {

    private final Screen screen;
    private final String pid;

    private int selectedRow = 0;
    private int scrollOffset = 0;
    private String filterText = "";
    private boolean isFiltering = false;
    private long[] deadlockedIds = new long[0];

    public ThreadsScreen(Screen screen, String pid) {
        this.screen = screen;
        this.pid = pid;
    }

    public void show() throws Exception {
        try (JMXConnector connector = JvmConnector.connect(pid)) {
            var mbsc = connector.getMBeanServerConnection();
            MetricsCollector collector = new MetricsCollector(mbsc);
            var threadBean = java.lang.management.ManagementFactory.newPlatformMXBeanProxy(
                    mbsc, java.lang.management.ManagementFactory.THREAD_MXBEAN_NAME, java.lang.management.ThreadMXBean.class);

            boolean running = true;
            JvmSnapshot snapshot = collector.capture();
            updateDeadlocks(threadBean);

            while (running) {
                // Вычисляем отфильтрованный список ПЕРЕД отрисовкой
                List<ThreadMetric> filteredThreads = applyFilter(snapshot.topThreads());

                // Отрисовка
                draw(snapshot, filteredThreads);
                screen.refresh();

                long start = System.currentTimeMillis();
                while (System.currentTimeMillis() - start < 1000) {
                    KeyStroke key = screen.pollInput();
                    if (key != null) {
                        boolean needRefresh = false;

                        if (isFiltering) {
                            handleFilterInput(key);
                            if (!isFiltering) break; // Выход из режима поиска - обновляем данные
                            needRefresh = true;
                        } else {
                            if (key.getKeyType() == KeyType.Escape || (key.getCharacter() != null && key.getCharacter() == 'q')) {
                                running = false;
                                break;
                            }

                            if (key.getCharacter() != null && key.getCharacter() == '/') {
                                isFiltering = true;
                                needRefresh = true;
                            } else if (key.getKeyType() == KeyType.ArrowDown) {
                                if (selectedRow < filteredThreads.size() - 1) {
                                    selectedRow++;
                                    needRefresh = true;
                                }
                            } else if (key.getKeyType() == KeyType.ArrowUp) {
                                if (selectedRow > 0) {
                                    selectedRow--;
                                    needRefresh = true;
                                }
                            } else if (key.getKeyType() == KeyType.Enter && !filteredThreads.isEmpty()) {
                                showStackTrace(mbsc, filteredThreads.get(selectedRow).id());
                                needRefresh = true; // После возврата перерисовываем
                            }
                        }

                        // Мгновенная перерисовка при навигации
                        if (needRefresh) {
                            filteredThreads = applyFilter(snapshot.topThreads()); // Обновляем фильтр если он изменился
                            updateScroll(filteredThreads);
                            draw(snapshot, filteredThreads);
                            screen.refresh();
                        }
                    }
                    Thread.sleep(10);
                }

                if (!running) break;
                snapshot = collector.capture();
                updateDeadlocks(threadBean);
            }
        }
    }

    // Методы updateDeadlocks, applyFilter, handleFilterInput, updateScroll остаются без изменений

    private void updateDeadlocks(java.lang.management.ThreadMXBean bean) {
        long[] ids = bean.findDeadlockedThreads();
        this.deadlockedIds = (ids != null) ? ids : new long[0];
    }

    private List<ThreadMetric> applyFilter(List<ThreadMetric> all) {
        if (filterText.isEmpty()) return all;
        String f = filterText.toLowerCase();
        return all.stream()
                .filter(t -> t.name().toLowerCase().contains(f) || String.valueOf(t.id()).contains(f))
                .collect(Collectors.toList());
    }

    private void handleFilterInput(KeyStroke key) {
        if (key.getKeyType() == KeyType.Enter || key.getKeyType() == KeyType.Escape) {
            isFiltering = false;
        } else if (key.getKeyType() == KeyType.Backspace) {
            if (!filterText.isEmpty()) filterText = filterText.substring(0, filterText.length() - 1);
        } else if (key.getCharacter() != null) {
            filterText += key.getCharacter();
        }
        selectedRow = 0;
        scrollOffset = 0;
    }

    private void updateScroll(List<ThreadMetric> threads) {
        int visibleRows = screen.getTerminalSize().getRows() - 7; // Учитываем хедер и футер
        if (selectedRow < scrollOffset) scrollOffset = selectedRow;
        if (selectedRow >= scrollOffset + visibleRows) scrollOffset = selectedRow - visibleRows + 1;
    }

    private void draw(JvmSnapshot snapshot, List<ThreadMetric> threads) {
        screen.clear();
        TextGraphics tg = screen.newTextGraphics();
        int width = screen.getTerminalSize().getColumns();
        int height = screen.getTerminalSize().getRows();

        // --- HEADER (Чистый заголовок) ---
        if (deadlockedIds.length > 0) {
            tg.setBackgroundColor(TextColor.ANSI.RED);
            tg.setForegroundColor(TextColor.ANSI.WHITE);
            tg.putString(1, 1, "!!! DEADLOCK DETECTED: " + deadlockedIds.length + " THREADS STUCK !!!");
        } else {
            tg.setForegroundColor(TextColor.ANSI.CYAN);
            tg.putString(1, 1, "THREADS MANAGER"); // Кнопки убраны
        }
        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);

        tg.setForegroundColor(TextColor.ANSI.DEFAULT);
        String status = String.format("Total: %d | Daemon: %d", snapshot.threadCount(), snapshot.daemonThreadCount());
        if (isFiltering) status += " | SEARCH: " + filterText + "_";
        tg.putString(1, 2, status);

        // --- TABLE ---
        int headerRow = 4;
        tg.setForegroundColor(TextColor.ANSI.YELLOW);
        tg.putString(1, headerRow, String.format("%-7s %-12s %6s   %s", "ID", "STATE", "CPU%", "NAME"));
        tg.putString(1, headerRow + 1, "-".repeat(width - 2));

        int listStart = headerRow + 2;
        int visibleRows = height - listStart - 2; // Оставляем 2 строки снизу (для футера и запаса)

        for (int i = 0; i < visibleRows; i++) {
            int idx = i + scrollOffset;
            if (idx >= threads.size()) break;

            ThreadMetric t = threads.get(idx);
            boolean isDeadlocked = false;
            for (long id : deadlockedIds) if (id == t.id()) { isDeadlocked = true; break; }

            String line = String.format("%-7d %-12s %6.1f%%   %s",
                    t.id(), t.state().toString(), t.cpuLoadPercent(), t.name());

            if (line.length() > width) line = line.substring(0, width - 1);

            if (idx == selectedRow) {
                tg.setBackgroundColor(TextColor.ANSI.WHITE);
                tg.setForegroundColor(TextColor.ANSI.BLACK);
            } else {
                tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
                if (isDeadlocked) tg.setForegroundColor(TextColor.ANSI.RED);
                else if (t.cpuLoadPercent() > 10) tg.setForegroundColor(TextColor.ANSI.YELLOW);
                else tg.setForegroundColor(TextColor.ANSI.GREEN);
            }

            tg.putString(1, listStart + i, String.format("%-" + (width-2) + "s", line));
        }

        // --- FOOTER (Кнопки управления) ---
        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
        tg.setForegroundColor(TextColor.ANSI.YELLOW);
        String footerHelp = " [/] Filter  [Enter] Trace  [Arrows] Navigate  [Q] Back ";
        tg.putString(0, height - 1, String.format("%-" + width + "s", footerHelp));
    }

    private void showStackTrace(javax.management.MBeanServerConnection mbsc, long threadId) {
        try {
            var threadBean = java.lang.management.ManagementFactory.newPlatformMXBeanProxy(
                    mbsc, java.lang.management.ManagementFactory.THREAD_MXBEAN_NAME, java.lang.management.ThreadMXBean.class);
            var info = threadBean.getThreadInfo(threadId, 100);
            if (info == null) return;

            List<String> lines = new ArrayList<>();
            lines.add("Name: " + info.getThreadName());
            lines.add("State: " + info.getThreadState());
            if (info.getLockName() != null) lines.add("Waiting on: " + info.getLockName() + " (Owner ID: " + info.getLockOwnerId() + ")");
            lines.add("-".repeat(40));

            for (StackTraceElement ste : info.getStackTrace()) {
                lines.add("  at " + ste.toString());
            }
            new TextViewerScreen(screen, "Stack Trace (ID: " + threadId + ")", lines).show();
        } catch (Exception ignored) {}
    }
}