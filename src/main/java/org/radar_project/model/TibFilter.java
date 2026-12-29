package org.radar_project.model;

import java.util.List;

/**
 * Restricts a TIB search, either to ontologies or to ontology collections. If both are empty, the
 * ontologies configured in {@code radar.tib.ontologies} apply.
 *
 * @param ontologies  TIB ontology ids, e.g. {@code envo}
 * @param collections TIB ontology collections, e.g. {@code NFDI4CHEM}; case-sensitive
 */
public record TibFilter(List<String> ontologies, List<String> collections) {

    public static final TibFilter NONE = new TibFilter(List.of(), List.of());

    public TibFilter {
        ontologies = List.copyOf(ontologies);
        collections = List.copyOf(collections);
    }

    public static TibFilter ofOntologies(List<String> ontologies) {
        return new TibFilter(ontologies, List.of());
    }

    public static TibFilter ofCollections(List<String> collections) {
        return new TibFilter(List.of(), collections);
    }

    public boolean isEmpty() {
        return ontologies.isEmpty() && collections.isEmpty();
    }
}
