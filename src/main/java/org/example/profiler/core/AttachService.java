package org.example.profiler.core;

import com.sun.tools.attach.VirtualMachine;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

public class AttachService {

    public record ClassRecord(int rank, long instances, long bytes, String className) {}

    public static List<ClassRecord> getHeapHistogram(String pid) throws Exception {
        VirtualMachine vm = null;
        try {
            vm = VirtualMachine.attach(pid);

            // 🔥 ИЗМЕНЕНИЕ: Используем Reflection вместо прямого каста к HotSpotVirtualMachine
            // Это позволяет избежать ошибок компиляции "package sun.tools.attach is not visible"
            InputStream in = heapHisto(vm, "-all");

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in))) {
                return parseHistogram(reader);
            }

        } finally {
            if (vm != null) vm.detach();
        }
    }

    /**
     * Вызывает метод heapHisto через рефлексию
     */
    private static InputStream heapHisto(VirtualMachine vm, String option) throws Exception {
        Class<?> vmClass = vm.getClass();

        // Ищем метод heapHisto
        Method method = vmClass.getMethod("heapHisto", Object[].class);

        // 🔥 ВАЖНОЕ ИЗМЕНЕНИЕ: Разрешаем доступ к приватному/внутреннему методу
        method.setAccessible(true);

        // Вызываем метод: vm.heapHisto(new Object[] { "-all" })
        return (InputStream) method.invoke(vm, (Object) new Object[] { option });
    }
    private static List<ClassRecord> parseHistogram(BufferedReader reader) throws Exception {
        List<ClassRecord> records = new ArrayList<>();
        String line;

        // Пропускаем заголовки пока не дойдем до данных
        while ((line = reader.readLine()) != null) {
            line = line.trim();
            if (line.isEmpty()) continue;

            // Заголовок обычно выглядит так: "num     #instances         #bytes  class name"
            // Или черточки "----------------------------------------------"
            // Нам нужно найти строку, которая начинается с цифры
            if (!Character.isDigit(line.charAt(0))) {
                continue;
            }

            try {
                // Разделяем по пробелам (один или несколько)
                String[] parts = line.split("\\s+");

                // Ожидаем формат: "1:   123   456   java.lang.String"
                if (parts.length >= 4) {
                    // parts[0] может быть "1:" -> убираем двоеточие
                    int rank = Integer.parseInt(parts[0].replace(":", ""));
                    long instances = Long.parseLong(parts[1]);
                    long bytes = Long.parseLong(parts[2]);
                    String name = parts[3];

                    records.add(new ClassRecord(rank, instances, bytes, name));
                }
            } catch (Exception e) {
                // Игнорируем строки, которые не распарсились (например, "Total")
            }
        }
        return records;
    }
}