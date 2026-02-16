package org.example.profiler.ui.screen;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import org.example.profiler.core.CpuSampler;
import org.example.profiler.core.JvmConnector;
import org.example.profiler.model.CallTreeNode;
import org.example.profiler.ui.ScreenView;

import javax.management.remote.JMXConnector;
import java.util.ArrayList;
import java.util.List;

public class CpuProfilerScreen implements ScreenView {

    private final Screen screen;
    private final String pid;

    // Состояние
    private int selectedRow = 0;
    private int scrollOffset = 0;

    // ФЛАГ: Показывать ли системные потоки
    private boolean showSystem = false;

    public CpuProfilerScreen(Screen screen, String pid) {
        this.screen = screen;
        this.pid = pid;
    }

    private record VisualRow(CallTreeNode node, int depth, String text, TextColor color) {}

    @Override
    public void show() throws Exception {
        screen.clear();
        screen.newTextGraphics().putString(2, 2, "Initializing CPU Sampler...");
        screen.refresh();

        try (JMXConnector connector = JvmConnector.connect(pid)) {
            CpuSampler sampler = new CpuSampler(connector.getMBeanServerConnection());
            sampler.start();

            boolean running = true;
            while (running) {
                CallTreeNode root = sampler.getRootNode();
                List<VisualRow> rows = new ArrayList<>();

                synchronized (root) {
                    buildVisualList(rows, root.getChildren(), 0, root.getTotalSamples());
                }

                drawUI(rows, sampler.getTotalSampleCount());
                screen.refresh();

                // Input loop
                long startLoop = System.currentTimeMillis();
                while (System.currentTimeMillis() - startLoop < 500) {
                    KeyStroke key = screen.pollInput();
                    if (key != null) {
                        if (key.getKeyType() == KeyType.Escape || (key.getCharacter() != null && key.getCharacter() == 'q')) {
                            running = false;
                            break;
                        } else if (key.getCharacter() != null && (key.getCharacter() == 'r' || key.getCharacter() == 'R')) {
                            sampler.reset();
                            selectedRow = 0;
                            scrollOffset = 0;
                        }
                        // КНОПКА [S]
                        else if (key.getCharacter() != null && (key.getCharacter() == 's' || key.getCharacter() == 'S')) {
                            showSystem = !showSystem; // Переключаем режим
                            // Сбрасываем выделение, так как список изменится
                            selectedRow = 0;
                            scrollOffset = 0;
                        }
                        // Навигация
                        else if (key.getKeyType() == KeyType.ArrowDown) {
                            if (selectedRow < rows.size() - 1) selectedRow++;
                            int visibleRows = screen.getTerminalSize().getRows() - 5;
                            if (selectedRow >= scrollOffset + visibleRows) {
                                scrollOffset = selectedRow - visibleRows + 1;
                            }
                        } else if (key.getKeyType() == KeyType.ArrowUp) {
                            if (selectedRow > 0) selectedRow--;
                            if (selectedRow < scrollOffset) {
                                scrollOffset = selectedRow;
                            }
                        }
                    }
                    Thread.sleep(20);
                }
            }
            sampler.stop();
            sampler.join();
        }
    }

    private void buildVisualList(List<VisualRow> rows, List<CallTreeNode> nodes, int depth, long rootTotal) {
        // Если режим Show System включен, показываем всё (порог 0).
        // Если выключен — скрываем совсем мелкий шум (< 0.1%)
        double threshold = showSystem ? 0.0 : 0.1;

        for (CallTreeNode node : nodes) {
            double percent = 0;
            if (rootTotal > 0) {
                percent = (double) node.getTotalSamples() / rootTotal * 100.0;
            }

            // 1. Проверка порога
            if (percent < threshold) continue;

            // Предварительная очистка имени для корректной проверки фильтров
            String rawClassName = node.getClassName();
            if (rawClassName.startsWith("java.base/")) rawClassName = rawClassName.replace("java.base/", "");

            // 2. Фильтрация системных пакетов (если не включен режим Show System)
            if (!showSystem && isNoise(rawClassName)) {
                continue;
            }

            long estimatedTimeMs = node.getTotalSamples() * CpuSampler.SAMPLE_INTERVAL_MS;

            String indent = " ".repeat(depth * 2);
            String name = formatClassName(node.getClassName()); // Форматируем для красоты

            String text = String.format("%s[%5.1f%% | %5d ms] %s.%s()",
                    indent, percent, estimatedTimeMs, name, node.getMethodName());

            TextColor color;
            if (percent > 50) color = TextColor.ANSI.RED;
            else if (percent > 20) color = TextColor.ANSI.YELLOW;
            else if (percent > 10) color = TextColor.ANSI.CYAN; // Чуть изменил цвета для наглядности
            else color = TextColor.ANSI.GREEN;

            rows.add(new VisualRow(node, depth, text, color));

            buildVisualList(rows, node.getChildren(), depth + 1, rootTotal);
        }
    }

    private boolean isNoise(String className) {
        // Важно: сюда должен приходить className уже без "java.base/"
        return className.startsWith("sun.nio.") ||
                className.startsWith("java.net.Socket") ||       // Скрываем сокеты, но оставляем остальной net
                className.startsWith("java.io.") ||
                className.startsWith("javax.management.") ||
                className.startsWith("sun.rmi.") ||
                className.startsWith("jdk.internal.") ||
                className.startsWith("java.lang.ref.Reference") || // Только Reference Handler
                className.startsWith("java.util.concurrent.locks"); // Скрываем внутренности локов, но не пулов
    }

    private void drawUI(List<VisualRow> rows, long totalSamples) {
        screen.clear();
        TextGraphics tg = screen.newTextGraphics();
        int height = screen.getTerminalSize().getRows();

        tg.putString(1, 1, "CPU SAMPLING - " + totalSamples + " samples.");
        tg.putString(1, 2, "----------------------------------------------------------------");

        int startY = 3;
        int visibleHeight = height - 5;

        if (selectedRow >= rows.size()) selectedRow = Math.max(0, rows.size() - 1);
        if (scrollOffset > selectedRow) scrollOffset = selectedRow;

        for (int i = 0; i < visibleHeight; i++) {
            int dataIndex = scrollOffset + i;
            if (dataIndex >= rows.size()) break;

            VisualRow row = rows.get(dataIndex);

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

        // 🔥 Обновляем подсказку в зависимости от режима
        String filterStatus = showSystem ? "[S] Hide System" : "[S] Show System";

        tg.putString(1, height - 1, String.format("[Esc] Back  [R] Reset  %s  Row: %d/%d",
                filterStatus, selectedRow + 1, rows.size()));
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