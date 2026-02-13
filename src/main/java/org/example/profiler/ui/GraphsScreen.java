package org.example.profiler.ui;

import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;
import org.example.profiler.core.JvmConnector;
import org.example.profiler.core.MetricsCollector;
import org.example.profiler.model.JvmSnapshot;

import javax.management.remote.JMXConnector;
import java.util.LinkedList;

public class GraphsScreen implements ScreenView {

    private final Screen screen;
    private final String pid;

    // История данных (храним последние N точек)
    // LinkedList удобен, чтобы удалять старые и добавлять новые
    private final LinkedList<Double> historyCpu = new LinkedList<>();
    private final LinkedList<Long> historyHeap = new LinkedList<>();
    private final LinkedList<Integer> historyThreads = new LinkedList<>();
    private final LinkedList<Integer> historyClasses = new LinkedList<>();

    private final int MAX_HISTORY = 100; // Сколько точек хранить

    public GraphsScreen(Screen screen, String pid) {
        this.screen = screen;
        this.pid = pid;
    }

    @Override
    public void show() throws Exception {
        try (JMXConnector connector = JvmConnector.connect(pid)) {
            MetricsCollector collector = new MetricsCollector(connector.getMBeanServerConnection());

            boolean running = true;
            while (running) {                // 1. Сбор данных
                JvmSnapshot snapshot = collector.capture();
                int classCount = collector.getLoadedClassCount();

                updateHistory(historyCpu, snapshot.processCpuLoad() * 100.0);
                updateHistory(historyHeap, snapshot.heap().getUsed() / 1024 / 1024); // в MB
                updateHistory(historyThreads, snapshot.threadCount());
                updateHistory(historyClasses, classCount);

                // 2. Отрисовка
                screen.clear();
                TextGraphics tg = screen.newTextGraphics();

                int w = screen.getTerminalSize().getColumns();
                int h = screen.getTerminalSize().getRows();

                // Делим экран на 4 части (с учетом отступов)
                int halfW = w / 2;
                int halfH = (h - 2) / 2; // -2 строки на заголовок и футер

                // Рисуем 4 графика
                // Top Left: Heap
                drawChart(tg, "Heap Memory (MB)", historyHeap, 0, 1, halfW, halfH, TextColor.ANSI.GREEN);

                // Top Right: Threads
                drawChart(tg, "Live Threads", historyThreads, halfW, 1, halfW, halfH, TextColor.ANSI.CYAN);

                // Bottom Left: Classes
                drawChart(tg, "Loaded Classes", historyClasses, 0, 1 + halfH, halfW, halfH, TextColor.ANSI.MAGENTA);

                // Bottom Right: CPU
                drawChart(tg, "CPU Load (%)", historyCpu, halfW, 1 + halfH, halfW, halfH, TextColor.ANSI.YELLOW);

                // Footer
                tg.setForegroundColor(TextColor.ANSI.DEFAULT);
                tg.putString(1, h - 1, "[Esc] Back  [R] Reset Data");

                screen.refresh();

                // 3. Пауза и обработка ввода
                long startLoop = System.currentTimeMillis();
                while (System.currentTimeMillis() - startLoop < 1000) {
                    KeyStroke key = screen.pollInput();
                    if (key != null) {
                        if (key.getKeyType() == KeyType.Escape || (key.getCharacter() != null && key.getCharacter() == 'q')) {
                            running = false;
                            break;
                        } else if (key.getCharacter() != null && (key.getCharacter() == 'r' || key.getCharacter() == 'R')) {
                            clearHistory();
                        }
                    }
                    Thread.sleep(50);
                }

            }
        }
    }

    private <T extends Number> void updateHistory(LinkedList<T> list, T value) {
        if (list.size() >= MAX_HISTORY) {
            list.removeFirst();
        }
        list.add(value);
    }

    private void clearHistory() {
        historyCpu.clear();
        historyHeap.clear();
        historyThreads.clear();
        historyClasses.clear();
    }

    // Универсальный метод рисования графика
    private void drawChart(TextGraphics tg, String title, LinkedList<? extends Number> data,
                           int x, int y, int width, int height, TextColor color) {

        // Рамка
        tg.setForegroundColor(TextColor.ANSI.WHITE);
        drawBox(tg, x, y, width, height);
        tg.putString(x + 2, y, " " + title + " "); // Заголовок поверх рамки

        if (data.isEmpty()) return;

        // Внутренняя область графика
        int graphX = x + 1;
        int graphY = y + 1;
        int graphW = width - 2;
        int graphH = height - 2;

        if (graphH <= 0 || graphW <= 0) return;

        // Находим Min/Max для масштабирования
        double min = Double.MAX_VALUE;
        double max = Double.MIN_VALUE;

        for (Number n : data) {
            double v = n.doubleValue();
            if (v < min) min = v;
            if (v > max) max = v;
        }

        // Небольшой отступ для красоты, чтобы линия не прилипала к краям, если значения одинаковые
        if (max == min) {
            max = min + 1;
            min = min - 1;
        }

        // Всегда показываем CPU от 0 до 100 (или авто-скейл, если хочешь)
        if (title.contains("CPU")) {
            min = 0;
            max = 100;
        }

        // Рисуем текущее значение
        Number currentVal = data.getLast();
        String valStr = String.format("%.1f", currentVal.doubleValue());
        tg.putString(x + width - valStr.length() - 2, y, valStr);

        // Рисуем линию
        tg.setForegroundColor(color);

        // Начинаем рисовать справа налево (от самых новых данных)
        for (int i = 0; i < graphW; i++) {
            int dataIndex = data.size() - 1 - i;
            if (dataIndex < 0) break;

            double val = data.get(dataIndex).doubleValue();

            // Нормализация значения: переводим значение в координату Y (от 0 до graphH)
            // Формула: (val - min) / (max - min)
            double normalized = (val - min) / (max - min);

            // Инвертируем Y, так как в терминале 0 сверху
            int plotY = (int) ((1.0 - normalized) * (graphH - 1));

            // Защита от выхода за границы
            if (plotY < 0) plotY = 0;
            if (plotY >= graphH) plotY = graphH - 1;

            // Рисуем точку (можно использовать '.', '*', 'o' или '+')
            tg.putString(graphX + graphW - 1 - i, graphY + plotY, ".");

            // Опционально: Заливка снизу (как Area Chart) - выглядит красиво
            // for (int fillY = plotY + 1; fillY < graphH; fillY++) {
            //    tg.putString(graphX + graphW - 1 - i, graphY + fillY, ":");
            // }
        }
    }

    private void drawBox(TextGraphics tg, int x, int y, int w, int h) {
        // Простая рамка символами
        // Верх и Низ
        for (int i = 0; i < w; i++) {
            tg.putString(x + i, y, "-");
            tg.putString(x + i, y + h - 1, "-");
        }
        // Бока
        for (int i = 0; i < h; i++) {
            tg.putString(x, y + i, "|");
            tg.putString(x + w - 1, y + i, "|");
        }
        // Углы
        tg.putString(x, y, "+");
        tg.putString(x + w - 1, y, "+");
        tg.putString(x, y + h - 1, "+");
        tg.putString(x + w - 1, y + h - 1, "+");
    }
}