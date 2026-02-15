import io.quarkus.rest.client.reactive.ClientBasicAuth;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.extensions.Extension;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestResponse;

import java.util.List;

import static io.quarkiverse.wiremock.autostub.WiremockAutoStubConstants.COLLECTION_SIZE;
import static io.quarkiverse.wiremock.autostub.WiremockAutoStubConstants.EXAMPLE;
import static io.quarkiverse.wiremock.autostub.WiremockAutoStubConstants.PATH;

@Path("/fruit")
@ClientBasicAuth(username = "hello", password = "${world}")
@RegisterRestClient(configKey = "fruity")
public interface FruityViceClient {

    @GET
    @Path("/all")
    @APIResponse(responseCode = "200")
    String[] getWithResponse();

    @GET
    @Path("/all2")
    Response getWithResponse2();

    @GET
    @Path("/all3/{name}")
    @APIResponse(responseCode = "401")
    @APIResponse(extensions = @Extension(name = EXAMPLE, value = """
                                                                 {
                                                                       "name" : "{{request.path.name}}",
                                                                       "family" : "Baldwin",
                                                                       "price" : {{100.50}},
                                                                       "nutritions" : {
                                                                         "carbohydrates" : 6015.77,
                                                                         "protein" : 7285.99,
                                                                         "fat" : 6376.92,
                                                                         "calories" : 3134.41,
                                                                         "sugar" : 1967.27
                                                                       }
                                                                 }
                                                                 """))
    RestResponse<Void> getWithResponse3();

    @GET
    @Path("/all4/{type}")
    @APIResponses({
            @APIResponse(responseCode = "200", extensions = {
                    @Extension(name = PATH + "type", value = "hello"),
                    @Extension(name = COLLECTION_SIZE, value = "50")
            })
    })
    RestResponse<List<Fruit>> getWithResponse4();
}
