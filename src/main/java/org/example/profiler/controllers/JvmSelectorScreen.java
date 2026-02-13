package org.example.profiler.controllers;

import com.googlecode.lanterna.graphics.TextGraphics;
import org.example.profiler.interfaces.ScreenController;

import com.googlecode.lanterna.screen.Screen;
import com.googlecode.lanterna.input.KeyStroke;

public class JvmSelectorScreen implements ScreenController {  private int selectedIndex = 0;

    @Override
    public void draw(Screen screen) {
        TextGraphics tg = screen.newTextGraphics();

        tg.putString(2, 1, "QweProfiler - JVM Selector");

        // временно, просто чтобы увидеть жизнь
        tg.putString(2, 3, "> 1234  DemoApplication");
        tg.putString(2, 4, "  5678  Kafka");
    }

    @Override
    public void onKey(KeyStroke key) {
        switch (key.getKeyType()) {
            case ArrowUp -> selectedIndex--;
            case ArrowDown -> selectedIndex++;
            case Enter -> System.out.println("Selected index: " + selectedIndex);
            default -> {}
        }

        if (key.getCharacter() != null && key.getCharacter() == 'q') {
            System.exit(0);
        }
    }
}
