package org.example.profiler.interfaces;


import com.googlecode.lanterna.screen.Screen;
import com.googlecode.lanterna.input.KeyStroke;

public interface ScreenController {
    void draw(Screen screen);
    void onKey(KeyStroke key);
}

