package com.vaanisetu.policy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class PolicyConfigLoader {

    public record PolicyBundle(List<PolicyDefinition> policies) {
    }

    private final Map<String, PolicyDefinition> policiesById = new LinkedHashMap<>();

    public PolicyConfigLoader(
            ResourceLoader resourceLoader,
            @Value("${vaanisetu.policies.location:classpath:policies/policies.yml}") String location) {
        Resource resource = resourceLoader.getResource(location);
        loadFromResource(resource);
    }

    public final void loadFromResource(Resource resource) {
        ObjectMapper yamlMapper = new ObjectMapper(new YAMLFactory());
        try (InputStream is = resource.getInputStream()) {
            PolicyBundle bundle = yamlMapper.readValue(is, PolicyBundle.class);
            policiesById.clear();
            if (bundle != null && bundle.policies() != null) {
                for (PolicyDefinition def : bundle.policies()) {
                    policiesById.put(def.id(), def);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load policies from " + resource, e);
        }
    }

    public List<PolicyDefinition> getAllPolicies() {
        return Collections.unmodifiableList(new ArrayList<>(policiesById.values()));
    }

    public void setEnabled(String policyId, boolean enabled) {
        PolicyDefinition existing = policiesById.get(policyId);
        if (existing != null) {
            policiesById.put(policyId, existing.withEnabled(enabled));
        }
    }

    public void setVersion(String policyId, String version) {
        PolicyDefinition existing = policiesById.get(policyId);
        if (existing != null) {
            policiesById.put(policyId, existing.withVersion(version));
        }
    }
}
