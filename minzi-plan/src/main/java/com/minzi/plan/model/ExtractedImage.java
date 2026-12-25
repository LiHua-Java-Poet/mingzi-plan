package com.minzi.plan.model;


import lombok.Data;

@Data
public class ExtractedImage {

    private String fileName;
    private String url;
    private String contentType;
    private long size;
    private byte[] data;
    private String base64Data;
    private int imageIndex;

    public ExtractedImage(String fileName,
                          String url,
                          String contentType,
                          long size,
                          byte[] data,
                          String base64Data,
                          int imageIndex) {
        this.fileName = fileName;
        this.url = url;
        this.contentType = contentType;
        this.size = size;
        this.data = data;
        this.base64Data = base64Data;
        this.imageIndex = imageIndex;
    }
}
