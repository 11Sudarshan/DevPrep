package com.devprep.service;

import io.qdrant.client.QdrantClient;
import io.qdrant.client.grpc.Collections.CollectionDescription;
import io.qdrant.client.grpc.Collections.CreateCollection;
import io.qdrant.client.grpc.Collections.Distance;
import io.qdrant.client.grpc.Collections.VectorParams;
import io.qdrant.client.grpc.Points.PointStruct;
import io.qdrant.client.grpc.Points.SearchPoints;
import io.qdrant.client.grpc.Points.ScoredPoint;
import io.qdrant.client.grpc.Points.UpdateResult;
import io.qdrant.client.grpc.Points.WithPayloadSelector;
import io.qdrant.client.grpc.JsonWithInt.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ExecutionException;

import static io.qdrant.client.PointIdFactory.id;
import static io.qdrant.client.ValueFactory.value;
import static io.qdrant.client.VectorsFactory.vectors;

@Service
public class QdrantService {

    private final QdrantClient qdrantClient;

    public QdrantService(QdrantClient qdrantClient) {
        this.qdrantClient = qdrantClient;
    }

    /**
     * Checks if a collection exists in Qdrant.
     */
    public boolean collectionExists(String collectionName) throws ExecutionException, InterruptedException {
        List<String> collections = qdrantClient.listCollectionsAsync().get();
        for (String col : collections) {
            if (col.equalsIgnoreCase(collectionName)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Creates a collection with Cosine distance and 384 dimensions if it doesn't exist.
     */
    public void createCollection(String collectionName) throws ExecutionException, InterruptedException {
        qdrantClient.createCollectionAsync(
                collectionName,
                VectorParams.newBuilder()
                        .setSize(384)
                        .setDistance(Distance.Cosine)
                        .build()
        ).get();
    }

    /**
     * Upserts a point into Qdrant.
     */
    public UpdateResult upsertPoint(String collectionName, UUID pointId, float[] vector, Map<String, String> payload) 
            throws ExecutionException, InterruptedException {
        
        Map<String, Value> grpcPayload = new HashMap<>();
        for (Map.Entry<String, String> entry : payload.entrySet()) {
            grpcPayload.put(entry.getKey(), value(entry.getValue()));
        }

        PointStruct point = PointStruct.newBuilder()
                .setId(id(pointId))
                .setVectors(vectors(vector))
                .putAllPayload(grpcPayload)
                .build();

        return qdrantClient.upsertAsync(collectionName, List.of(point)).get();
    }

    /**
     * Performs a cosine similarity search against a collection.
     */
    public List<ScoredPoint> search(String collectionName, float[] queryVector, int limit) 
            throws ExecutionException, InterruptedException {
        
        List<Float> queryList = new ArrayList<>(queryVector.length);
        for (float f : queryVector) {
            queryList.add(f);
        }

        SearchPoints searchRequest = SearchPoints.newBuilder()
                .setCollectionName(collectionName)
                .addAllVector(queryList)
                .setLimit(limit)
                .setWithPayload(WithPayloadSelector.newBuilder().setEnable(true).build())
                .build();

        return qdrantClient.searchAsync(searchRequest).get();
    }
}
