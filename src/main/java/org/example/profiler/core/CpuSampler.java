package org.example.profiler.core;

import org.example.profiler.model.CallTreeNode;

import javax.management.MBeanServerConnection;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.concurrent.atomic.AtomicBoolean;

public class CpuSampler implements Runnable {

    public static final int SAMPLE_INTERVAL_MS = 20;

    private final ThreadMXBean threadMXBean;
    private final CallTreeNode rootNode;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private long totalSampleCount = 0;

    // 🔥 1. Добавляем поле для хранения потока
    private Thread samplerThread;

    public CpuSampler(MBeanServerConnection mbsc) throws Exception {
        this.threadMXBean = ManagementFactory.newPlatformMXBeanProxy(
                mbsc, ManagementFactory.THREAD_MXBEAN_NAME, ThreadMXBean.class
        );
        this.rootNode = new CallTreeNode("root", "root");
    }

    public void start() {
        if (running.get()) return; // Защита от двойного запуска
        running.set(true);

        // 🔥 2. Сохраняем ссылку на поток
        samplerThread = new Thread(this);
        samplerThread.start();
    }

    public void stop() {
        running.set(false);
    }

    // 🔥 3. Добавляем метод ожидания остановки
    public void join() {
        try {
            if (samplerThread != null) {
                samplerThread.join(); // Ждем, пока поток реально умрет
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public void reset() {
        synchronized (rootNode) {
            totalSampleCount = 0;
            rootNode.clear();
        }
    }

    public CallTreeNode getRootNode() {
        synchronized (rootNode) {
            return rootNode;
        }
    }

    public long getTotalSampleCount() {
        return totalSampleCount;
    }

    @Override
    public void run() {
        while (running.get()) {
            try {
                long loopStart = System.currentTimeMillis();

                // Проверяем соединение перед вызовом, хотя это не панацея
                ThreadInfo[] threads = threadMXBean.dumpAllThreads(false, false);

                synchronized (rootNode) {
                    totalSampleCount++;
                    for (ThreadInfo thread : threads) {
                        // 1. Проверяем, что поток живой
                        if (thread.getThreadState() != Thread.State.RUNNABLE) continue;

                        // 2. 🔥 НОВОЕ: Фильтруем системный мусор JMX/RMI
                        String tName = thread.getThreadName();
                        if (tName.startsWith("RMI TCP") ||
                                tName.startsWith("JMX server") ||
                                tName.startsWith("JMX client") ||
                                tName.startsWith("Attach Listener") ||
                                tName.startsWith("Common-Cleaner")) {
                            continue;
                        }

                        processStackTrace(thread.getStackTrace());
                    }
                    rootNode.sortChildren();
                }

                long workTime = System.currentTimeMillis() - loopStart;
                long sleepTime = SAMPLE_INTERVAL_MS - workTime;
                if (sleepTime > 0) {
                    Thread.sleep(sleepTime);
                }
            } catch (Exception e) {
                // Если мы останавливаемся, ошибки соединения ожидаемы
                if (running.get()) {
                    e.printStackTrace();
                }
            }
        }
    }

    private void processStackTrace(StackTraceElement[] stack) {
        CallTreeNode currentNode = rootNode;
        currentNode.increment();

        for (int i = stack.length - 1; i >= 0; i--) {
            StackTraceElement element = stack[i];
            currentNode = currentNode.getOrCreateChild(element.getClassName(), element.getMethodName());
            currentNode.increment();
        }
    }
}