package com.lendbridge.config;

import com.lendbridge.domain.decision.CreditDecisionEngine;
import com.lendbridge.domain.decision.DecisionPolicy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class DomainConfig {

    @Bean
    CreditDecisionEngine creditDecisionEngine(LendBridgeProperties props) {
        LendBridgeProperties.Decision d = props.decision();
        return new CreditDecisionEngine(new DecisionPolicy(d.rejectBelowScore(), d.reviewBelowScore(),
                d.maxDebtToIncome(), d.annualInterestRate()));
    }
}
