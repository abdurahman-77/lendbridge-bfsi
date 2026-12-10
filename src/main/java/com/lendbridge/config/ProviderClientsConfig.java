package com.lendbridge.config;

import com.lendbridge.adapter.out.ProviderEndpoint;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.web.client.RestClient;

@Configuration
@ConditionalOnProperty(prefix = "lendbridge.providers", name = "mode", havingValue = "http", matchIfMissing = true)
public class ProviderClientsConfig {

    @Bean
    @Qualifier("kyc")
    ProviderEndpoint kycEndpoint(ProvidersProperties p, RestClient.Builder builder, Environment env) {
        return new ProviderEndpoint(p.kyc(), builder.clone(), env);
    }

    @Bean
    @Qualifier("bureau")
    ProviderEndpoint bureauEndpoint(ProvidersProperties p, RestClient.Builder builder, Environment env) {
        return new ProviderEndpoint(p.bureau(), builder.clone(), env);
    }

    @Bean
    @Qualifier("coreBanking")
    ProviderEndpoint coreBankingEndpoint(ProvidersProperties p, RestClient.Builder builder, Environment env) {
        return new ProviderEndpoint(p.coreBanking(), builder.clone(), env);
    }
}
