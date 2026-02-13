package org.example.profiler;

import com.sun.tools.attach.VirtualMachine;
import com.sun.tools.attach.VirtualMachineDescriptor;

import javax.management.MBeanServerConnection;
import javax.management.remote.JMXConnector;
import javax.management.remote.JMXConnectorFactory;
import javax.management.remote.JMXServiceURL;
import java.util.Properties;

public class JvmMetadata {

    public static MBeanServerConnection connectToJVM(String pid) throws Exception {
        VirtualMachine vm = VirtualMachine.attach(pid);

        // Проверяем, запущен ли JMX агент
        Properties agentProps = vm.getSystemProperties();
        String connectorAddress = vm.getAgentProperties().getProperty("com.sun.management.jmxremote.localConnectorAddress");

        if (connectorAddress == null) {
            // если JMX ещё не включен, включаем встроенный
            String agent = vm.getSystemProperties().getProperty("java.home") +
                    "/lib/management-agent.jar";
            vm.loadAgent(agent);
            connectorAddress = vm.getAgentProperties().getProperty("com.sun.management.jmxremote.localConnectorAddress");
        }

        JMXServiceURL url = new JMXServiceURL(connectorAddress);
        JMXConnector jmxConnector = JMXConnectorFactory.connect(url);
        return jmxConnector.getMBeanServerConnection();
    }
}
