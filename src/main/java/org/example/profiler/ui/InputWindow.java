package org.example.profiler.ui;


import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;

public class InputWindow {

    public static String show(Screen screen, String title, String prompt) throws Exception {
        StringBuilder input = new StringBuilder();
        int w = 50;
        int h = 6;
        int x = (screen.getTerminalSize().getColumns() - w) / 2;
        int y = (screen.getTerminalSize().getRows() - h) / 2;

        while (true) {
            // Рисуем модальное окно поверх всего
            TextGraphics tg = screen.newTextGraphics();

            // Заливка фона (чтобы перекрыть нижний слой)
            tg.setBackgroundColor(TextColor.ANSI.BLUE);
            for (int i = 0; i < h; i++) {
                tg.putString(x, y + i, " ".repeat(w));
            }

            // Рамка и текст
            tg.setForegroundColor(TextColor.ANSI.WHITE);
            tg.putString(x + 1, y + 1, title);
            tg.putString(x + 1, y + 2, prompt);

            // Поле ввода
            tg.setBackgroundColor(TextColor.ANSI.WHITE);
            tg.setForegroundColor(TextColor.ANSI.BLACK);
            String displayInput = input.toString() + "_"; // Курсор
            tg.putString(x + 2, y + 4, String.format("%-46s", displayInput));

            screen.refresh();

            KeyStroke key = screen.readInput();
            if (key.getKeyType() == KeyType.Escape) {
                return null; // Отмена
            } else if (key.getKeyType() == KeyType.Enter) {
                return input.toString(); // Подтверждение
            } else if (key.getKeyType() == KeyType.Backspace) {
                if (input.length() > 0) input.deleteCharAt(input.length() - 1);
            } else if (key.getCharacter() != null) {
                input.append(key.getCharacter());
            }
        }
    }
}