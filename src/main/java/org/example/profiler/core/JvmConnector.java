package org.example.profiler.core;

import com.sun.tools.attach.VirtualMachine;
import javax.management.MBeanServerConnection;
import javax.management.remote.JMXConnector;
import javax.management.remote.JMXConnectorFactory;
import javax.management.remote.JMXServiceURL;
import java.io.File;
import java.io.IOException;

public class JvmConnector {

    public static JMXConnector connect(String pid) throws Exception {
        VirtualMachine vm = VirtualMachine.attach(pid);

        // Попытка 1: Получить адрес, если агент уже запущен
        String address = vm.getAgentProperties()
                .getProperty("com.sun.management.jmxremote.localConnectorAddress");

        // Попытка 2: Если агента нет, загружаем его динамически
        if (address == null) {
            String javaHome = vm.getSystemProperties().getProperty("java.home");
            String agentPath = javaHome + File.separator + "lib" + File.separator + "management-agent.jar";

            try {
                vm.loadAgent(agentPath);
            } catch (Exception e) {
                // Иногда loadAgent падает, но адрес все равно появляется, или агент уже есть
            }

            address = vm.getAgentProperties()
                    .getProperty("com.sun.management.jmxremote.localConnectorAddress");
        }

        // Важно: отсоединяемся от VirtualMachine API, но оставляем JMX соединение
        vm.detach();

        if (address == null) {
            throw new IOException("Не удалось получить JMX адрес для PID " + pid);
        }

        JMXServiceURL url = new JMXServiceURL(address);
        return JMXConnectorFactory.connect(url);
    }
}