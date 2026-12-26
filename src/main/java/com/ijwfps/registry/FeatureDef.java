package com.ijwfps.registry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable declarative descriptor for a single self-contained IJWFPS optimization feature.
 */
public record FeatureDef(
        String id,
        Domain domain,
        RiskBand riskBand,
        String rfcId,
        List<String> mixins,
        List<String> dependsOn,
        List<String> requiresMods,
        Map<String, String> supportedModRanges,
        List<String> conflictsWith,
        String summary) {

    public FeatureDef {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(domain, "domain");
        Objects.requireNonNull(riskBand, "riskBand");
        Objects.requireNonNull(rfcId, "rfcId");
        mixins = List.copyOf(mixins);
        dependsOn = List.copyOf(dependsOn);
        requiresMods = List.copyOf(requiresMods);
        supportedModRanges = Map.copyOf(supportedModRanges);
        conflictsWith = List.copyOf(conflictsWith);
        summary = Objects.requireNonNull(summary, "summary");
        if (id.isBlank()) {
            throw new IllegalArgumentException("Feature id must not be blank");
        }
        if (mixins.isEmpty()) {
            throw new IllegalArgumentException("Feature " + id + " must declare at least one mixin");
        }
    }

    public static Builder builder(String id, Domain domain, RiskBand riskBand) {
        return new Builder(id, domain, riskBand);
    }

    public static final class Builder {
        private final String id;
        private final Domain domain;
        private final RiskBand riskBand;
        private String rfcId = "V3-LEGACY";
        private final List<String> mixins = new ArrayList<>();
        private final List<String> dependsOn = new ArrayList<>();
        private final List<String> requiresMods = new ArrayList<>();
        private final Map<String, String> supportedModRanges = new LinkedHashMap<>();
        private final List<String> conflictsWith = new ArrayList<>();
        private String summary = "";

        private Builder(String id, Domain domain, RiskBand riskBand) {
            this.id = id;
            this.domain = domain;
            this.riskBand = riskBand;
        }

        public Builder rfc(String rfcId) {
            this.rfcId = rfcId;
            return this;
        }

        public Builder mixins(String... relativeMixinNames) {
            for (String m : relativeMixinNames) {
                this.mixins.add(m);
            }
            return this;
        }

        public Builder dependsOn(String... featureIds) {
            for (String dep : featureIds) {
                this.dependsOn.add(dep);
            }
            return this;
        }

        public Builder requiresMods(String... modIds) {
            for (String mod : modIds) {
                this.requiresMods.add(mod);
            }
            return this;
        }

        public Builder supportedModRange(String modId, String fabricPredicate) {
            this.supportedModRanges.put(modId, fabricPredicate);
            return this;
        }

        public Builder conflictsWith(String... modIds) {
            for (String mod : modIds) {
                this.conflictsWith.add(mod);
            }
            return this;
        }

        public Builder summary(String summary) {
            this.summary = summary;
            return this;
        }

        public FeatureDef build() {
            return new FeatureDef(
                    this.id,
                    this.domain,
                    this.riskBand,
                    this.rfcId,
                    this.mixins,
                    this.dependsOn,
                    this.requiresMods,
                    this.supportedModRanges,
                    this.conflictsWith,
                    this.summary);
        }
    }
}
