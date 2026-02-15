import io.vertx.core.json.JsonObject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import org.eclipse.microprofile.rest.client.annotation.ClientHeaderParam;
import org.jboss.resteasy.reactive.RestQuery;

import java.time.LocalDate;
import java.util.List;

@Path("/valk")
//@RegisterRestClient(configKey = "valk")
@ClientHeaderParam(name = "X-API-TOKEN", value = "VALK-SECRET-TOKEN")
public interface VanDerValkClient {

    @GET
    List<JsonObject> searchRooms(@RestQuery LocalDate startDate, @RestQuery LocalDate endDate, @RestQuery String city, @RestQuery int persons);
}
