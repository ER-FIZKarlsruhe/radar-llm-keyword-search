package org.radar_project.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.radar_project.config.TibProperties;
import org.radar_project.model.NormdataCandidate;
import org.radar_project.model.NormdataSource;
import org.radar_project.model.TibFilter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.ArrayList;
import java.util.List;

/**
 * Searches ontology terms via the TIB Terminology Service.
 */
@Service
public class TibService {

    private static final String FIELD_LIST = "iri,label,synonym,ontology_name,short_form,type";
    /**
     * Only the fields the matching compares the keyword with. Without it TIB also searches descriptions and
     * other fields, so that terms whose label equals the keyword can rank below {@code radar.tib.max-results}.
     */
    private static final String QUERY_FIELDS = "label,synonym";

    private final RestClient restClient;
    private final TibProperties properties;

    public TibService(@Qualifier("tib") RestClient restClient, TibProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    /**
     * Searches the ontologies configured in {@code radar.tib.ontologies} (all if empty).
     *
     * @throws RestClientException if the search fails
     */
    public List<NormdataCandidate> search(String term) {
        return search(term, TibFilter.NONE);
    }

    /**
     * Searches the ontologies or the ontology collections of the filter. A collection filter replaces
     * {@code radar.tib.ontologies} instead of being combined with it, because the TIB search returns the
     * union of the {@code ontology} and the collection restriction.
     *
     * @param filter restriction of the search; if empty, {@code radar.tib.ontologies} applies
     * @throws RestClientException if the search fails
     */
    public List<NormdataCandidate> search(String term, TibFilter filter) {
        List<String> collections = filter.collections();
        List<String> effectiveOntologies = !collections.isEmpty() ? List.of()
                : filter.ontologies().isEmpty() ? properties.ontologies() : filter.ontologies();
        // URI variables, so that collection names like "FID move" are encoded
        List<Object> uriVariables = new ArrayList<>();
        uriVariables.add(term);
        uriVariables.addAll(collections);
        SearchResponse response = restClient.get()
                .uri(builder -> {
                    builder.path("/search")
                            .queryParam("q", "{q}")
                            .queryParam("rows", properties.maxResults())
                            .queryParam("fieldList", FIELD_LIST)
                            .queryParam("queryFields", QUERY_FIELDS);
                    if (!effectiveOntologies.isEmpty()) {
                        builder.queryParam("ontology", String.join(",", effectiveOntologies));
                    }
                    if (!collections.isEmpty()) {
                        builder.queryParam("schema", "collection");
                        for (int i = 0; i < collections.size(); i++) {
                            builder.queryParam("classification", "{collection" + i + "}");
                        }
                    }
                    return builder.build(uriVariables.toArray());
                })
                .retrieve()
                .body(SearchResponse.class);
        if (response == null || response.response() == null || response.response().docs() == null) {
            return List.of();
        }
        return response.response().docs().stream()
                .map(doc -> new NormdataCandidate(NormdataSource.TIB, doc.shortForm(), doc.iri(), doc.label(),
                        doc.synonym(), doc.ontologyName(), doc.type() == null ? List.of() : List.of(doc.type())))
                .toList();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SearchResponse(Result response) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Result(List<Doc> docs) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Doc(String iri,
               String label,
               List<String> synonym,
               @JsonProperty("ontology_name") String ontologyName,
               @JsonProperty("short_form") String shortForm,
               String type) {
    }
}
