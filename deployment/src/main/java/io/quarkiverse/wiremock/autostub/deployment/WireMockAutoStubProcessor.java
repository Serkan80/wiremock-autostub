package io.quarkiverse.wiremock.autostub.deployment;

import io.quarkiverse.wiremock.autostub.WireMockAutoStubConfig;
import io.quarkus.deployment.IsProduction;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.GeneratedResourceBuildItem;
import io.quarkus.logging.Log;
import org.jboss.jandex.DotName;

import java.io.IOException;

public class WireMockAutoStubProcessor {
    private static final String FEATURE = "wiremock-autostub";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep(onlyIfNot = IsProduction.class)
    void analyzeRestClients(CombinedIndexBuildItem combinedIndex, BuildProducer<GeneratedResourceBuildItem> generatedResourceProducer, WireMockAutoStubConfig config) {
        // Only proceed if enabled AND in test profile
        if (!config.enabled()) {
            Log.info("WireMock AutoStub: Skipping stub generation (disabled or not in test mode)");
            return;
        }

        Log.info("WireMock AutoStub: Starting REST client analysis for stub generation");

        var index = combinedIndex.getIndex();
        var generator = new WireMockRestClientStubGenerator(config);

        // Find all interfaces annotated with @RegisterRestClient
        var restClientAnnotations = index.getAnnotations(DotName.createSimple("org.eclipse.microprofile.rest.client.inject.RegisterRestClient"));

        Log.infof("Found %d REST clients to analyze", restClientAnnotations.size());

        for (var annotation : restClientAnnotations) {
            var clientInterface = annotation.target().asClass();
            try {
                generator.generateStubsForClient(clientInterface, generatedResourceProducer);
            } catch (IOException e) {
                Log.errorf("Failed to generate stubs for client %s: %s", clientInterface.simpleName(), e.getMessage());
            }
        }

        Log.info("WireMock AutoStub: Stub generation completed");
    }
}