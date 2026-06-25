package com.devprep.config;

import io.grpc.ManagedChannel;
import io.grpc.netty.shaded.io.grpc.netty.GrpcSslContexts;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import io.grpc.netty.shaded.io.netty.handler.ssl.SslContext;
import io.grpc.netty.shaded.io.netty.handler.ssl.util.InsecureTrustManagerFactory;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.QdrantGrpcClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class QdrantConfig {

    @Value("${qdrant.host}")
    private String host;

    @Value("${qdrant.port}")
    private int port;

    @Value("${qdrant.apiKey:}")
    private String apiKey;

    @Value("${qdrant.useTls:false}")
    private boolean useTls;

    @Bean
    public QdrantClient qdrantClient() {
        String cleanHost = host.trim();
        if (cleanHost.startsWith("https://")) {
            cleanHost = cleanHost.substring(8);
        } else if (cleanHost.startsWith("http://")) {
            cleanHost = cleanHost.substring(7);
        }
        if (cleanHost.contains(":")) {
            cleanHost = cleanHost.split(":")[0];
        }
        if (cleanHost.endsWith("/")) {
            cleanHost = cleanHost.substring(0, cleanHost.length() - 1);
        }

        ManagedChannel channel;
        if (useTls) {
            try {
                SslContext sslContext = GrpcSslContexts.forClient()
                        .trustManager(InsecureTrustManagerFactory.INSTANCE)
                        .build();

                channel = NettyChannelBuilder.forAddress(cleanHost, port)
                        .sslContext(sslContext)
                        .build();
            } catch (Exception e) {
                throw new RuntimeException("Failed to initialize insecure gRPC SSL channel for Qdrant Cloud", e);
            }
        } else {
            channel = NettyChannelBuilder.forAddress(cleanHost, port)
                    .usePlaintext()
                    .build();
        }

        QdrantGrpcClient.Builder builder = QdrantGrpcClient.newBuilder(channel);
        
        if (apiKey != null && !apiKey.trim().isEmpty()) {
            builder.withApiKey(apiKey);
        }
        
        return new QdrantClient(builder.build());
    }
}
