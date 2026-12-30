package org.radar_project.service;

import org.junit.jupiter.api.Test;
import org.radar_project.model.ExtractRequest;
import org.radar_project.model.ExtractionResult;
import org.radar_project.model.KeywordIri;
import org.radar_project.model.MatchType;
import org.radar_project.model.NormdataMatch;
import org.radar_project.model.NormdataSource;
import org.radar_project.model.Terminology;
import org.radar_project.model.TibFilter;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class KeywordExtractionServiceTest {

    private final OllamaService ollamaService = mock(OllamaService.class);
    private final KeywordMatchService keywordMatchService = mock(KeywordMatchService.class);
    private final KeywordExtractionService service = new KeywordExtractionService(ollamaService, keywordMatchService);

    @Test
    void passesSelectedModelToOllama() {
        when(ollamaService.extract("Text", "keyword-extractor2", null)).thenReturn(new ExtractionResult("de", List.of("Zeolith")));

        Map<String, KeywordIri> result = service.extract(new ExtractRequest("Text", Terminology.NONE, "keyword-extractor2"));

        assertThat(result.keySet()).containsExactly("Zeolith");
    }

    @Test
    void passesRequestedMaxKeywordsToOllama() {
        when(ollamaService.extract("Text", "keyword-extractor", 3)).thenReturn(new ExtractionResult("de", List.of("Zeolith")));

        Map<String, KeywordIri> result = service.extract(
                new ExtractRequest("Text", Terminology.NONE, "keyword-extractor", null, null, 3));

        assertThat(result.keySet()).containsExactly("Zeolith");
    }

    @Test
    void returnsKeywordsWithoutLookupForTerminologyNone() {
        when(ollamaService.extract("Text", "keyword-extractor", null)).thenReturn(new ExtractionResult("de", List.of("Zeolith", "Katalyse")));

        Map<String, KeywordIri> result = service.extract(new ExtractRequest("Text", Terminology.NONE, "keyword-extractor"));

        assertThat(result.keySet()).containsExactly("Zeolith", "Katalyse");
        assertThat(result.values()).containsOnlyNulls();
        verifyNoInteractions(keywordMatchService);
    }

    @Test
    void defaultsToTerminologyNone() {
        assertThat(new ExtractRequest("Text", null, "keyword-extractor").terminology()).isEqualTo(Terminology.NONE);
    }

    @Test
    void mapsGndMatchAndKeepsKeywordOrderAndNulls() {
        when(ollamaService.extract("Text", "keyword-extractor", null)).thenReturn(new ExtractionResult("de", List.of("Katalyse", "Zeolith")));
        Map<String, NormdataMatch> matches = new HashMap<>();
        matches.put("Zeolith", new NormdataMatch(NormdataSource.GND, "4190779-6", "https://d-nb.info/gnd/4190779-6",
                "Zeolith", "Zeolithe", null, List.of("SubjectHeading"), MatchType.ALTERNATIVE_LABEL, 0.9));
        matches.put("Katalyse", null);
        when(keywordMatchService.bestMatches(List.of("Katalyse", "Zeolith"), Set.of(NormdataSource.GND),
                NormdataSource.GND)).thenReturn(matches);

        Map<String, KeywordIri> result = service.extract(new ExtractRequest("Text", Terminology.GND, "keyword-extractor"));

        assertThat(result.keySet()).containsExactly("Katalyse", "Zeolith");
        assertThat(result.get("Katalyse")).isNull();
        assertThat(result.get("Zeolith")).isEqualTo(new KeywordIri("https://d-nb.info/gnd/4190779-6", "Zeolith",
                "Zeolithe", null, NormdataSource.GND, "GND", "https://d-nb.info/gnd/", "4190779-6",
                MatchType.ALTERNATIVE_LABEL));
    }

    @Test
    void mapsTibMatchAndPrefersTibOnTieForNonGermanText() {
        when(ollamaService.extract("Text", "keyword-extractor", null)).thenReturn(new ExtractionResult("en", List.of("zeolite")));
        when(keywordMatchService.bestMatches(List.of("zeolite"), EnumSet.allOf(NormdataSource.class), NormdataSource.TIB))
                .thenReturn(Map.of("zeolite", new NormdataMatch(NormdataSource.TIB, "CHEBI_48729",
                        "http://purl.obolibrary.org/obo/CHEBI_48729", "zeolite", "zeolite", "chebi", List.of("class"),
                        MatchType.EXACT, 1.0)));

        Map<String, KeywordIri> result = service.extract(new ExtractRequest("Text", Terminology.BOTH, "keyword-extractor"));

        assertThat(result.get("zeolite")).isEqualTo(new KeywordIri("http://purl.obolibrary.org/obo/CHEBI_48729",
                "zeolite", "zeolite", "chebi", NormdataSource.TIB, "Other", "http://purl.obolibrary.org/obo/",
                "CHEBI_48729", MatchType.EXACT));
    }

    @Test
    void prefersGndOnTieForGermanText() {
        when(ollamaService.extract("Text", "keyword-extractor", null)).thenReturn(new ExtractionResult("de", List.of("Zeolith")));
        when(keywordMatchService.bestMatches(anyList(), anySet(), any())).thenReturn(Map.of());

        service.extract(new ExtractRequest("Text", Terminology.BOTH, "keyword-extractor"));

        verify(keywordMatchService).bestMatches(List.of("Zeolith"), EnumSet.allOf(NormdataSource.class),
                NormdataSource.GND);
    }

    @Test
    void searchesOnlyTibForTerminologyTib() {
        when(ollamaService.extract("Text", "keyword-extractor", null)).thenReturn(new ExtractionResult("de", List.of("Zeolith")));
        Map<String, NormdataMatch> noMatch = new HashMap<>();
        noMatch.put("Zeolith", null);
        when(keywordMatchService.bestMatches(anyList(), anySet(), any())).thenReturn(noMatch);

        Map<String, KeywordIri> result = service.extract(new ExtractRequest("Text", Terminology.TIB, "keyword-extractor"));

        verify(keywordMatchService).bestMatches(List.of("Zeolith"), Set.of(NormdataSource.TIB), NormdataSource.GND);
        assertThat(result).containsEntry("Zeolith", null);
    }

    @Test
    void returnsOnlyKeywordsKeptByMatchServiceInKeywordOrder() {
        when(ollamaService.extract("Text", "keyword-extractor", null))
                .thenReturn(new ExtractionResult("de", List.of("Zeolith", "zeolith", "Katalyse")));
        Map<String, NormdataMatch> merged = new LinkedHashMap<>();
        merged.put("Zeolith", null);
        merged.put("Katalyse", null);
        when(keywordMatchService.bestMatches(List.of("Zeolith", "zeolith", "Katalyse"), EnumSet.allOf(NormdataSource.class),
                NormdataSource.GND)).thenReturn(merged);

        Map<String, KeywordIri> result = service.extract(new ExtractRequest("Text", Terminology.BOTH, "keyword-extractor"));

        assertThat(result.keySet()).containsExactly("Zeolith", "Katalyse");
    }

    @Test
    void keepsKeywordVariantsWithoutNormdataLookup() {
        when(ollamaService.extract("Text", "keyword-extractor", null))
                .thenReturn(new ExtractionResult("de", List.of("Zeolith", "zeolith")));

        Map<String, KeywordIri> result = service.extract(new ExtractRequest("Text", Terminology.NONE, "keyword-extractor"));

        assertThat(result.keySet()).containsExactly("Zeolith", "zeolith");
        verifyNoInteractions(keywordMatchService);
    }

    @Test
    void ontologyFilterSearchesGivenOntologiesAndDropsKeywordsWithoutMatch() {
        when(ollamaService.extract("Text", "keyword-extractor", null))
                .thenReturn(new ExtractionResult("en", List.of("soil", "weather", "sequence alignment")));
        Map<String, NormdataMatch> matches = new LinkedHashMap<>();
        matches.put("soil", new NormdataMatch(NormdataSource.TIB, "ENVO_00001998",
                "http://purl.obolibrary.org/obo/ENVO_00001998", "soil", "soil", "envo", List.of("class"),
                MatchType.EXACT, 1.0));
        matches.put("weather", null);
        matches.put("sequence alignment", new NormdataMatch(NormdataSource.TIB, "operation_0292",
                "http://edamontology.org/operation_0292", "Sequence alignment", "Sequence alignment", "edam",
                List.of("class"), MatchType.NORMALIZED, 0.8));
        List<String> ontologies = List.of("envo", "edam");
        when(keywordMatchService.bestMatches(List.of("soil", "weather", "sequence alignment"),
                Set.of(NormdataSource.TIB), NormdataSource.TIB, TibFilter.ofOntologies(ontologies))).thenReturn(matches);

        Map<String, KeywordIri> result = service.extract(
                new ExtractRequest("Text", Terminology.TIB, "keyword-extractor", ontologies));

        assertThat(result.keySet()).containsExactly("soil", "sequence alignment");
        assertThat(result.values()).doesNotContainNull();
        assertThat(result.get("sequence alignment").ontologyName()).isEqualTo("edam");
    }

    @Test
    void ontologyFilterWithBothRestrictsOnlyTibAndKeepsKeywordsWithoutMatch() {
        when(ollamaService.extract("Text", "keyword-extractor", null))
                .thenReturn(new ExtractionResult("de", List.of("Zeolith", "Wetter", "soil")));
        Map<String, NormdataMatch> matches = new LinkedHashMap<>();
        matches.put("Zeolith", new NormdataMatch(NormdataSource.GND, "4190779-6",
                "https://d-nb.info/gnd/4190779-6", "Zeolith", "Zeolith", null, List.of(), MatchType.EXACT, 1.0));
        matches.put("Wetter", null);
        matches.put("soil", new NormdataMatch(NormdataSource.TIB, "ENVO_00001998",
                "http://purl.obolibrary.org/obo/ENVO_00001998", "soil", "soil", "envo", List.of("class"),
                MatchType.EXACT, 1.0));
        List<String> ontologies = List.of("envo");
        when(keywordMatchService.bestMatches(List.of("Zeolith", "Wetter", "soil"),
                EnumSet.allOf(NormdataSource.class), NormdataSource.GND, TibFilter.ofOntologies(ontologies)))
                .thenReturn(matches);

        Map<String, KeywordIri> result = service.extract(
                new ExtractRequest("Text", Terminology.BOTH, "keyword-extractor", ontologies));

        assertThat(result.keySet()).containsExactly("Zeolith", "Wetter", "soil");
        assertThat(result.get("Zeolith").source()).isEqualTo(NormdataSource.GND);
        assertThat(result.get("Wetter")).isNull();
        assertThat(result.get("soil").ontologyName()).isEqualTo("envo");
    }

    @Test
    void ontologyFilterRejectsTerminologiesWithoutTib() {
        for (Terminology terminology : List.of(Terminology.GND, Terminology.NONE)) {
            ExtractRequest request = new ExtractRequest("Text", terminology, "keyword-extractor", List.of("envo"));

            assertThatThrownBy(() -> service.extract(request))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("tib")
                    .hasMessageContaining(terminology.value());
        }
        verifyNoInteractions(ollamaService, keywordMatchService);
    }

    @Test
    void collectionFilterSearchesGivenCollectionsAndDropsKeywordsWithoutMatch() {
        when(ollamaService.extract("Text", "keyword-extractor", null))
                .thenReturn(new ExtractionResult("en", List.of("zeolite", "weather")));
        Map<String, NormdataMatch> matches = new LinkedHashMap<>();
        matches.put("zeolite", new NormdataMatch(NormdataSource.TIB, "CHEBI_48729",
                "http://purl.obolibrary.org/obo/CHEBI_48729", "zeolite", "zeolite", "chebi", List.of("class"),
                MatchType.EXACT, 1.0));
        matches.put("weather", null);
        when(keywordMatchService.bestMatches(List.of("zeolite", "weather"), Set.of(NormdataSource.TIB),
                NormdataSource.TIB, TibFilter.ofCollections(List.of("NFDI4CHEM")))).thenReturn(matches);

        Map<String, KeywordIri> result = service.extract(
                new ExtractRequest("Text", null, "keyword-extractor", null, List.of("NFDI4CHEM")));

        assertThat(result.keySet()).containsExactly("zeolite");
    }

    @Test
    void collectionFilterWithBothKeepsKeywordsWithoutMatch() {
        when(ollamaService.extract("Text", "keyword-extractor", null))
                .thenReturn(new ExtractionResult("en", List.of("weather")));
        Map<String, NormdataMatch> matches = new LinkedHashMap<>();
        matches.put("weather", null);
        when(keywordMatchService.bestMatches(List.of("weather"), EnumSet.allOf(NormdataSource.class),
                NormdataSource.TIB, TibFilter.ofCollections(List.of("NFDI4CHEM")))).thenReturn(matches);

        Map<String, KeywordIri> result = service.extract(
                new ExtractRequest("Text", Terminology.BOTH, "keyword-extractor", null, List.of("NFDI4CHEM")));

        assertThat(result).containsOnlyKeys("weather");
        assertThat(result.get("weather")).isNull();
    }

    @Test
    void rejectsOntologyTogetherWithOntologyCollection() {
        ExtractRequest request = new ExtractRequest("Text", Terminology.TIB, "keyword-extractor",
                List.of("envo"), List.of("NFDI4CHEM"));

        assertThatThrownBy(() -> service.extract(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("'ontology'")
                .hasMessageContaining("'ontology_collection'");
        verifyNoInteractions(ollamaService, keywordMatchService);
    }

    @Test
    void collectionFilterRejectsTerminologiesWithoutTib() {
        ExtractRequest request = new ExtractRequest("Text", Terminology.GND, "keyword-extractor", null,
                List.of("NFDI4CHEM"));

        assertThatThrownBy(() -> service.extract(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("'ontology_collection'")
                .hasMessageContaining("gnd");
        verifyNoInteractions(ollamaService, keywordMatchService);
    }

    @Test
    void ontologyCollectionIsTrimmedButKeepsItsCase() {
        ExtractRequest request = new ExtractRequest("Text", null, "m", null,
                List.of(" NFDI4CHEM, FID move ", "", "NFDI4CHEM"));

        assertThat(request.ontologyCollection()).containsExactly("NFDI4CHEM", "FID move");
        assertThat(request.terminology()).isEqualTo(Terminology.TIB);
    }

    @Test
    void ontologyDefaultsTerminologyToTib() {
        assertThat(new ExtractRequest("Text", null, "keyword-extractor", List.of("envo")).terminology())
                .isEqualTo(Terminology.TIB);
    }

    @Test
    void ontologyIsNormalized() {
        assertThat(new ExtractRequest("Text", null, "m", List.of(" FAIR, edam ", "", "envo", "fair")).ontology())
                .containsExactly("fair", "edam", "envo");
        assertThat(new ExtractRequest("Text", null, "m", List.of(" ", ",")).terminology()).isEqualTo(Terminology.NONE);
    }

    @Test
    void usesLastIriSegmentWhenTibShortFormIsMissing() {
        when(ollamaService.extract("Text", "keyword-extractor", null)).thenReturn(new ExtractionResult("en", List.of("zeolite")));
        when(keywordMatchService.bestMatches(anyList(), anySet(), any()))
                .thenReturn(Map.of("zeolite", new NormdataMatch(NormdataSource.TIB, null,
                        "http://purl.obolibrary.org/obo/CHEBI_48729", "zeolite", "zeolite", "chebi", List.of(),
                        MatchType.EXACT, 1.0)));

        KeywordIri iri = service.extract(new ExtractRequest("Text", Terminology.TIB, "keyword-extractor")).get("zeolite");

        assertThat(iri.classificationCode()).isEqualTo("CHEBI_48729");
        assertThat(iri.schemeUri()).isEqualTo("http://purl.obolibrary.org/obo/");
    }
}
