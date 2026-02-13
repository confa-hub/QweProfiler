//package org.example.profiler;
//
//import com.googlecode.lanterna.graphics.TextGraphics;
//import com.googlecode.lanterna.input.KeyStroke;
//import com.googlecode.lanterna.input.KeyType;
//import com.googlecode.lanterna.screen.Screen;
//import org.example.profiler.jmx.JvmMetricsCollector;
//import org.example.profiler.model.JvmSnapshot;
//
//
//import javax.management.remote.JMXConnector;
//
//public class MetadataScreen {
//
//    private final String pid;
//    private final String displayName;
//    private final Screen screen;
//
//    public MetadataScreen(String pid, String displayName, Screen screen) {
//        this.pid = pid;
//        this.displayName = displayName;
//        this.screen = screen;
//    }
//
//    public void run() throws Exception {
//
//        // 1️⃣ attach + JMX
//        JMXConnector connector = JvmAttachService.attach(pid);
//
//        // 2️⃣ создаём collector через фабрику
//        JvmMetricsCollector collector =
//                JvmMetricsFactory.create(connector);
//
//        try {
//            while (true) {
//                screen.clear();
//                TextGraphics tg = screen.newTextGraphics();
//
//                JvmSnapshot snapshot = collector.snapshot();
//
//                tg.putString(2, 1, "QweProfiler - JVM Metadata");
//                tg.putString(2, 2, "PID: " + pid + " " + displayName);
//
//                tg.putString(2, 3, "Uptime: " + snapshot.getUptimeMillis() / 1000 + "s");
//
//                tg.putString(2, 4, "Heap: " +
//                        snapshot.getHeap().getUsed() / 1024 / 1024 + "MB / " +
//                        snapshot.getHeap().getMax() / 1024 / 1024 + "MB");
//
//                tg.putString(2, 5, "Non-Heap: " +
//                        snapshot.getNonHeap().getUsed() / 1024 / 1024 + "MB / " +
//                        snapshot.getNonHeap().getMax() / 1024 / 1024 + "MB");
//
//                tg.putString(2, 6, "Threads: " + snapshot.getThreadCount());
//
//                tg.putString(2, 7, "CPU: " +
//                        String.format("%.1f", snapshot.getProcessCpuLoad() * 100) + "%");
//
//                screen.refresh();
//
//                KeyStroke key = screen.pollInput();
//                if (key != null && key.getKeyType() == KeyType.Escape) {
//                    break;
//                }
//
//                Thread.sleep(1000);
//            }
//        } finally {
//            connector.close(); // 🔥 важно
//        }
//    }
//
//}
