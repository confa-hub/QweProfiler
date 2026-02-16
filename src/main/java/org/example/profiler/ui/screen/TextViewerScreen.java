package org.example.profiler.ui.screen;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.TextColor;
import com.googlecode.lanterna.graphics.TextGraphics;
import com.googlecode.lanterna.input.KeyStroke;
import com.googlecode.lanterna.input.KeyType;
import com.googlecode.lanterna.screen.Screen;

import java.util.List;

public class TextViewerScreen {

    private final Screen screen;
    private final String title;
    private final List<String> lines;
    private int scrollOffset = 0;

    public TextViewerScreen(Screen screen, String title, List<String> lines) {
        this.screen = screen;
        this.title = title;
        this.lines = lines;
    }

    public void show() throws Exception {
        while (true) {
            screen.clear();
            TextGraphics tg = screen.newTextGraphics();
            TerminalSize size = screen.getTerminalSize();

            // Header
            tg.setBackgroundColor(TextColor.ANSI.BLUE);
            tg.setForegroundColor(TextColor.ANSI.WHITE);
            tg.putString(0, 0, " " + title + " (Arrows to scroll, Esc to close) ");
            for (int i = title.length() + 2; i < size.getColumns(); i++) {
                tg.putString(i, 0, " ");
            }

            // Content
            tg.setBackgroundColor(TextColor.ANSI.DEFAULT);
            tg.setForegroundColor(TextColor.ANSI.WHITE);

            int maxRows = size.getRows() - 2;
            for (int i = 0; i < maxRows; i++) {
                int lineIndex = scrollOffset + i;
                if (lineIndex < lines.size()) {
                    tg.putString(1, i + 1, lines.get(lineIndex));
                }
            }

            screen.refresh();

            KeyStroke key = screen.readInput();
            if (key.getKeyType() == KeyType.Escape) {
                break;
            } else if (key.getKeyType() == KeyType.ArrowDown) {
                if (scrollOffset < lines.size() - maxRows) scrollOffset++;
            } else if (key.getKeyType() == KeyType.ArrowUp) {
                if (scrollOffset > 0) scrollOffset--;
            }
        }
    }
}