package org.radar_project.service;

import org.jspecify.annotations.Nullable;
import org.radar_project.model.ExtractRequest;
import org.radar_project.model.ExtractionResult;
import org.radar_project.model.KeywordIri;
import org.radar_project.model.NormdataMatch;
import org.radar_project.model.NormdataSource;
import org.radar_project.model.Terminology;
import org.radar_project.model.TibFilter;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Extracts keywords with the LLM and looks them up in the requested terminology, in the response
 * format of radar-keyword-search's {@code /extract-iris}.
 */
@Service
public class KeywordExtractionService {

    static final String GND_SCHEME_URI = "https://d-nb.info/gnd/";
    static final String KEYWORD_SCHEME_GND = "GND";
    static final String KEYWORD_SCHEME_OTHER = "Other";

    private final OllamaService ollamaService;
    private final KeywordMatchService keywordMatchService;

    public KeywordExtractionService(OllamaService ollamaService, KeywordMatchService keywordMatchService) {
        this.ollamaService = ollamaService;
        this.keywordMatchService = keywordMatchService;
    }

    /**
     * Returns the best match per keyword, in the order the model returned the keywords. The value is
     * null if no match was found, a search failed, or the terminology is {@code none}. With a lookup,
     * keywords that differ only in their normalized form are returned once (the first variant);
     * without a lookup ({@code none}) all keywords are returned as extracted. If the request restricts the
     * TIB lookup to ontologies or to ontology collections, terminology {@code tib} returns only keywords with
     * a match in one of them (no null values); terminology {@code both} searches the GND unrestricted and
     * keeps null values.
     *
     * @throws IllegalArgumentException if the request selects a model that is not configured, gives both
     *                                  ontologies and ontology collections, or combines one of them with a
     *                                  terminology other than {@code tib} or {@code both}
     * @throws ExternalServiceException if the keyword extraction fails
     */
    public Map<String, @Nullable KeywordIri> extract(ExtractRequest request) {
        boolean collectionFilter = !request.ontologyCollection().isEmpty();
        if (collectionFilter && !request.ontology().isEmpty()) {
            throw new IllegalArgumentException(
                    "Only one of the parameters 'ontology' and 'ontology_collection' can be given");
        }
        boolean ontologyFilter = collectionFilter || !request.ontology().isEmpty();
        if (ontologyFilter && !request.terminology().sources().contains(NormdataSource.TIB)) {
            throw new IllegalArgumentException("Parameter '" + (collectionFilter ? "ontology_collection" : "ontology")
                    + "' is only supported with terminology 'tib' or 'both', not '"
                    + request.terminology().value() + "'");
        }
        // Only a pure TIB lookup drops unmatched keywords; with 'both' they stay, as without ontologies.
        boolean dropUnmatched = ontologyFilter && request.terminology() == Terminology.TIB;
        ExtractionResult extraction = ollamaService.extract(request.text(), request.model(),
                request.maxKeywords());
        Set<NormdataSource> sources = request.terminology().sources();
        Map<String, @Nullable NormdataMatch> matches;
        if (sources.isEmpty()) {
            matches = Map.of();
        } else if (ontologyFilter) {
            matches = keywordMatchService.bestMatches(extraction.keywords(), sources,
                    preferredOnTie(extraction.language()),
                    new TibFilter(request.ontology(), request.ontologyCollection()));
        } else {
            matches = keywordMatchService.bestMatches(extraction.keywords(), sources,
                    preferredOnTie(extraction.language()));
        }

        Collection<String> keywords = sources.isEmpty() ? extraction.keywords() : matches.keySet();
        Map<String, @Nullable KeywordIri> result = new LinkedHashMap<>();
        for (String keyword : keywords) {
            NormdataMatch match = matches.get(keyword);
            if (match == null && dropUnmatched) {
                continue;
            }
            result.put(keyword, match == null ? null : toKeywordIri(match));
        }
        return result;
    }

    /** Like radar-keyword-search: on a tie the GND wins for German texts, TIB otherwise. */
    private static NormdataSource preferredOnTie(@Nullable String language) {
        return language != null && language.toLowerCase(Locale.ROOT).startsWith("de")
                ? NormdataSource.GND
                : NormdataSource.TIB;
    }

    private static KeywordIri toKeywordIri(NormdataMatch match) {
        return switch (match.source()) {
            case GND -> new KeywordIri(match.uri(), match.label(), match.matchedLabel(), null, NormdataSource.GND,
                    KEYWORD_SCHEME_GND, GND_SCHEME_URI,
                    match.id() != null ? match.id() : lastSegment(match.uri()), match.matchType());
            case TIB -> new KeywordIri(match.uri(), match.label(), match.matchedLabel(), match.vocabulary(),
                    NormdataSource.TIB, KEYWORD_SCHEME_OTHER, schemeUri(match.uri()),
                    match.id() != null ? match.id() : lastSegment(match.uri()), match.matchType());
        };
    }

    /** The IRI up to and including its last '/', as radar-keyword-search and radar-frontend split TIB IRIs. */
    private static @Nullable String schemeUri(@Nullable String iri) {
        int slash = iri == null ? -1 : iri.lastIndexOf('/');
        return slash < 0 ? null : iri.substring(0, slash + 1);
    }

    private static @Nullable String lastSegment(@Nullable String iri) {
        return iri == null ? null : iri.substring(iri.lastIndexOf('/') + 1);
    }
}
