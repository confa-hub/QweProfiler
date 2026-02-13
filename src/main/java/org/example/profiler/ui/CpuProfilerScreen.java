package org.example.profiler.ui;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import org.example.profiler.core.CpuSampler;
import org.example.profiler.core.JvmConnector;
import org.example.profiler.model.CallTreeNode;

import javax.management.remote.JMXConnector;
import java.util.ArrayList;
import java.util.List;

public class CpuProfilerScreen implements ScreenView {

    private final Screen screen;
    private final String pid;

    // Состояние навигации
    private int selectedRow = 0;
    private int scrollOffset = 0;

    public CpuProfilerScreen(Screen screen, String pid) {
        this.screen = screen;
        this.pid = pid;
    }

    // Вспомогательный класс для отрисовки
    private record VisualRow(CallTreeNode node, int depth, String text, TextColor color) {}

    @Override
    public void show() throws Exception {
        screen.clear();
        screen.newTextGraphics().putString(2, 2, "Initializing CPU Sampler...");
        screen.refresh();

        try (JMXConnector connector = JvmConnector.connect(pid)) {
            // 1. Запуск сэмплера
            CpuSampler sampler = new CpuSampler(connector.getMBeanServerConnection());
            sampler.start();

            boolean running = true;
            while (running) {
                // Подготовка данных
                CallTreeNode root = sampler.getRootNode();
                List<VisualRow> rows = new ArrayList<>();

                // Генерируем плоский список строк для отрисовки
                synchronized (root) {
                    buildVisualList(rows, root.getChildren(), 0, root.getTotalSamples());
                }

                // Отрисовка
                drawUI(rows, sampler.getTotalSampleCount());
                screen.refresh();

                // Обработка ввода (Non-blocking)
                long startLoop = System.currentTimeMillis();
                while (System.currentTimeMillis() - startLoop < 500) {
                    KeyStroke key = screen.pollInput();
                    if (key != null) {
                        if (key.getKeyType() == KeyType.Escape || (key.getCharacter() != null && key.getCharacter() == 'q')) {
                            running = false;
                            break;
                        }
                        else if (key.getCharacter() != null && (key.getCharacter() == 'r' || key.getCharacter() == 'R')) {
                            sampler.reset();
                            selectedRow = 0;
                            scrollOffset = 0;
                        }
                        // --- НАВИГАЦИЯ ---
                        else if (key.getKeyType() == KeyType.ArrowDown) {
                            if (selectedRow < rows.size() - 1) selectedRow++;
                            // Скроллим вниз, если курсор ушел за экран
                            int visibleRows = screen.getTerminalSize().getRows() - 5;
                            if (selectedRow >= scrollOffset + visibleRows) {
                                scrollOffset = selectedRow - visibleRows + 1;
                            }
                        }
                        else if (key.getKeyType() == KeyType.ArrowUp) {
                            if (selectedRow > 0) selectedRow--;
                            // Скроллим вверх
                            if (selectedRow < scrollOffset) {
                                scrollOffset = selectedRow;
                            }
                        }
                    }
                    Thread.sleep(20);
                }
            }

            // Остановка
            sampler.stop();
            sampler.join();
        }
    }

    // Рекурсивно превращает дерево в список строк
    private void buildVisualList(List<VisualRow> rows, List<CallTreeNode> nodes, int depth, long rootTotal) {
        for (CallTreeNode node : nodes) {
            double percent = 0;
            if (rootTotal > 0) {
                percent = (double) node.getTotalSamples() / rootTotal * 100.0;
            }

            // Фильтр мелочи (< 0.5%), чтобы не засорять список
            if (percent < 0.5) continue;

            long estimatedTimeMs = node.getTotalSamples() * CpuSampler.SAMPLE_INTERVAL_MS;

            String indent = " ".repeat(depth * 2);
            String name = formatClassName(node.getClassName());

            String text = String.format("%s[%5.1f%% | %5d ms] %s.%s()",
                    indent, percent, estimatedTimeMs, name, node.getMethodName());

            TextColor color;
            if (percent > 50) color = TextColor.ANSI.RED;
            else if (percent > 20) color = TextColor.ANSI.YELLOW;
            else if (percent > 5) color = TextColor.ANSI.CYAN;
            else color = TextColor.ANSI.GREEN;

            rows.add(new VisualRow(node, depth, text, color));

            // Рекурсия
            buildVisualList(rows, node.getChildren(), depth + 1, rootTotal);
        }
    }

    private void drawUI(List<VisualRow> rows, long totalSamples) {
        screen.clear();
        TextGraphics tg = screen.newTextGraphics();
        int height = screen.getTerminalSize().getRows();

        // Header
        tg.putString(1, 1, "CPU SAMPLING - " + totalSamples + " samples. (Arrows to move, R to Reset)");
        tg.putString(1, 2, "----------------------------------------------------------------");

        // Viewport (область просмотра)
        int startY = 3;
        int visibleHeight = height - 5; // Оставляем место под футер

        // Защита от вылета индекса, если список уменьшился после Reset
        if (selectedRow >= rows.size()) selectedRow = Math.max(0, rows.size() - 1);
        if (scrollOffset > selectedRow) scrollOffset = selectedRow;

        for (int i = 0; i < visibleHeight; i++) {
            int dataIndex = scrollOffset + i;
            if (dataIndex >= rows.size()) break;

            VisualRow row = rows.get(dataIndex);

            // Логика выделения строки (Highlight)
            if (dataIndex == selectedRow) {
                tg.setBackgroundColor(TextColor.ANSI.WHITE);
                tg.setForegroundColor(TextColor.ANSI.BLACK);
            } else {
                tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
                tg.setForegroundColor(row.color());
            }

            tg.putString(1, startY + i, row.text());
        }

        // Footer
        tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
        tg.setForegroundColor(TextColor.ANSI.DEFAULT);
        tg.putString(1, height - 1, String.format("[Esc] Back  [R] Reset  Row: %d/%d", selectedRow + 1, rows.size()));
    }

    private String formatClassName(String name) {
        if (name.startsWith("java.base/")) name = name.replace("java.base/", "");
        if (name.startsWith("java.lang.")) name = name.substring(10);
        if (name.startsWith("java.util.")) name = name.substring(10);

        if (name.length() > 35 && name.contains(".")) {
            name = "..." + name.substring(name.lastIndexOf('.'));
        }
        return name;
    }
}