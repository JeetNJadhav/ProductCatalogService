package com.example.productcatalog.documents;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.elasticsearch.annotations.Document;
import org.springframework.data.elasticsearch.annotations.Field;
import org.springframework.data.elasticsearch.annotations.FieldType;
import org.springframework.data.elasticsearch.annotations.InnerField;
import org.springframework.data.elasticsearch.annotations.MultiField;
import org.springframework.data.elasticsearch.annotations.Setting;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Document(indexName = "products", createIndex = false)
@Setting(shards = 1, replicas = 0)
public class ProductDocument {

    @Id
    @Field(type = FieldType.Keyword)
    private String id;

    @MultiField(mainField = @Field(type = FieldType.Text),
            otherFields = @InnerField(suffix = "keyword", type = FieldType.Keyword))
    private String name;

    @Field(type = FieldType.Text)
    private String description;

    @MultiField(mainField = @Field(type = FieldType.Text),
            otherFields = @InnerField(suffix = "keyword", type = FieldType.Keyword))
    private String brand;

    // MySQL is authoritative for exact monetary values. Do not assume a
    // two-decimal scale until the deployed schema has been checked.
    @Field(type = FieldType.Double)
    private BigDecimal price;

    @Field(type = FieldType.Keyword)
    private List<String> categoryIds = new ArrayList<>();

    @Field(type = FieldType.Keyword, index = false, docValues = false)
    private String slug;

    @Field(type = FieldType.Keyword, index = false, docValues = false)
    private String primaryImageUrl;

    @Field(type = FieldType.Keyword, index = false, docValues = false)
    private String primaryImageAltText;
}
