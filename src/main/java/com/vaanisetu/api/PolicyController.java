package com.vaanisetu.api;

import com.vaanisetu.policy.PolicyConfigLoader;
import com.vaanisetu.policy.PolicyDefinition;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/policies")
public class PolicyController {

    private final PolicyConfigLoader configLoader;

    public PolicyController(PolicyConfigLoader configLoader) {
        this.configLoader = configLoader;
    }

    @GetMapping
    public List<PolicyDefinition> listPolicies() {
        return configLoader.getAllPolicies();
    }
}
