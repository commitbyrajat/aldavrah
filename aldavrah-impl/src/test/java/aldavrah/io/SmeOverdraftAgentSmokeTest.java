package aldavrah.io;

import io.aldavrah.orchestrator.core.AgentInvocation;
import io.aldavrah.orchestrator.core.InvocationMode;
import io.aldavrah.orchestrator.model.AgentDefinition;
import io.aldavrah.orchestrator.model.RagDefinition;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import junit.framework.TestCase;

public class SmeOverdraftAgentSmokeTest extends TestCase {
    public void testSmeOverdraftAgentConfigurationIsCoherent() throws Exception {
        String agent = readResource("/agents/sme-overdraft-advisor.yaml");
        String rag = readResource("/rag/sme-overdraft-journey.yaml");
        String workflow = readResource("/workflows/sme-overdraft-bdi.yaml");

        assertTrue(agent.contains("sme-overdraft-advisor:"));
        assertTrue(agent.contains("provider: ${ALDAVRAH_MODEL_PROVIDER:openai}"));
        assertTrue(agent.contains("model: ${ALDAVRAH_MODEL_NAME:gpt-5-mini}"));
        assertTrue(agent.contains("knowledgeBase: sme-overdraft-journey"));

        assertTrue(rag.contains("sme-overdraft-journey:"));
        assertTrue(rag.contains("collection: sme_overdraft_journey"));

        assertTrue(workflow.contains("name: sme-overdraft-bdi"));
        assertTrue(workflow.contains("pattern: bdi"));
        assertTrue(workflow.contains("ref: sme-overdraft-advisor"));
        assertTrue(workflow.contains("ref: sme-overdraft-journey"));

        AgentDefinition agentDefinition = new AgentDefinition(
                "sme-overdraft-advisor",
                "openai",
                "gpt-5-mini",
                "You are an SME overdraft journey agent running inside Aldavrah.",
                Map.of("memory", "postgres", "rag", "sme-overdraft-journey"));
        RagDefinition ragDefinition = new RagDefinition(
                "sme-overdraft-journey",
                Map.of("type", "llm"),
                Map.of("qdrant", Map.of("collection", "sme_overdraft_journey", "topK", 12)),
                Map.of("strategy", "reciprocal-rank-fusion"),
                Map.of("model", "configurable"));
        AgentInvocation invocation = new AgentInvocation(
                agentDefinition.id(),
                Map.of(
                        "mobileNumber", "9876543210",
                        "panNumber", "ABCDE1234F",
                        "udyamNumber", "UDYAM-KA-12-1234567"),
                InvocationMode.WAIT_FOR_RESULT);

        assertEquals("sme-overdraft-advisor", invocation.agentId());
        assertEquals("sme-overdraft-journey", ragDefinition.id());
        assertEquals(InvocationMode.WAIT_FOR_RESULT, invocation.mode());
    }

    public void testDockerBackedAgentDependenciesAreReachable() throws Exception {
        assertLocalPortReachable(5432);
        assertLocalPortReachable(6333);
    }

    public void testAllWorkflowResourcesUseSmeOverdraftJourney() throws Exception {
        for (List<String> workflow : List.of(
                List.of("sme-overdraft-bdi", "bdi"),
                List.of("sme-overdraft-blackboard", "blackboard"),
                List.of("sme-overdraft-debate", "debate"),
                List.of("sme-overdraft-goap", "goap"),
                List.of("sme-overdraft-p2p", "p2p"),
                List.of("sme-overdraft-voting", "voting"))) {
            String yaml = readResource("/workflows/" + workflow.getFirst() + ".yaml");
            assertTrue(yaml.contains("name: " + workflow.getFirst()));
            assertTrue(yaml.contains("pattern: " + workflow.get(1)));
            assertTrue(yaml.contains("sme-overdraft"));
            assertFalse(yaml.contains("portfolio"));
        }
    }

    private static String readResource(String path) throws IOException {
        try (InputStream input = SmeOverdraftAgentSmokeTest.class.getResourceAsStream(path)) {
            assertNotNull("Missing classpath resource " + path, input);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void assertLocalPortReachable(int port) throws IOException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", port), 2_000);
        }
    }
}
