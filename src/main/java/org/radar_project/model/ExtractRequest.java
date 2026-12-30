package org.radar_project.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Request of {@code POST /api/keywords/extract}.
 *
 * @param text               the text to extract keywords from
 * @param terminology        where the keywords are looked up; if missing {@link Terminology#TIB} when ontologies
 *                           or ontology collections are given, otherwise {@link Terminology#NONE} (keywords only)
 * @param model              Ollama model to extract the keywords with; required, must be one of
 *                           {@code radar.ollama.models}
 * @param ontology           optional TIB ontology ids (e.g. {@code fair}, {@code edam}, {@code envo}, {@code efo})
 *                           to restrict the TIB lookup to. Accepts a list, a single string or a comma separated
 *                           string; ids are trimmed and lower-cased, blank entries dropped. Only allowed with
 *                           terminology {@code tib} (only keywords with a match in one of them are returned) or
 *                           {@code both} (GND is searched unrestricted, keywords without a match keep a null
 *                           value).
 * @param ontologyCollection optional TIB ontology collections (e.g. {@code NFDI4CHEM}) to restrict the TIB lookup
 *                           to, JSON property {@code ontology_collection}. Same formats and terminology rules as
 *                           {@code ontology}, but the names are case-sensitive and only trimmed. Must not be
 *                           combined with {@code ontology}.
 * @param maxKeywords        optional maximum number of keywords to extract, JSON property {@code max_keywords}.
 *                           Must be between 1 and {@code radar.ollama.max-keywords}; if missing or outside that
 *                           range, {@code radar.ollama.max-keywords} applies.
 */
public record ExtractRequest(@NotBlank @Size(max = 100_000) String text, Terminology terminology,
                             @NotBlank @Size(max = 200) String model,
                             @JsonFormat(with = JsonFormat.Feature.ACCEPT_SINGLE_VALUE_AS_ARRAY)
                             @Size(max = 50)
                             List<@Size(max = 100) @Pattern(regexp = "[a-z0-9._-]+") String> ontology,
                             @JsonProperty("ontology_collection")
                             @JsonFormat(with = JsonFormat.Feature.ACCEPT_SINGLE_VALUE_AS_ARRAY)
                             @Size(max = 50)
                             List<@Size(max = 100) @Pattern(regexp = "[\\p{L}0-9 ._-]+") String> ontologyCollection,
                             @JsonProperty("max_keywords") @Nullable Integer maxKeywords) {

    public ExtractRequest {
        ontology = ontology == null ? List.of()
                : split(ontology).map(value -> value.toLowerCase(Locale.ROOT)).distinct().toList();
        ontologyCollection = ontologyCollection == null ? List.of() : split(ontologyCollection).distinct().toList();
        if (terminology == null) {
            terminology = ontology.isEmpty() && ontologyCollection.isEmpty() ? Terminology.NONE : Terminology.TIB;
        }
    }

    public ExtractRequest(String text, Terminology terminology, String model, List<String> ontology,
                          List<String> ontologyCollection) {
        this(text, terminology, model, ontology, ontologyCollection, null);
    }

    public ExtractRequest(String text, Terminology terminology, String model, List<String> ontology) {
        this(text, terminology, model, ontology, null, null);
    }

    public ExtractRequest(String text, Terminology terminology, String model) {
        this(text, terminology, model, null, null, null);
    }

    /** The non-blank, trimmed entries of the values, each of which may be a comma separated list. */
    private static Stream<String> split(List<String> values) {
        return values.stream()
                .filter(value -> value != null)
                .flatMap(value -> Arrays.stream(value.split(",")))
                .map(String::strip)
                .filter(value -> !value.isEmpty());
    }
}
