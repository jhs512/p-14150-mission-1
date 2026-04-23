package com.ll;


import java.time.LocalDateTime;

public class Article {
    private Long id;
    private String title;
    private String body;
    private boolean isblind;
    private LocalDateTime createddate;
    private LocalDateTime modifieddate;

    public Article()
    {

    }
    public Long getId() {
        return id;
    }

    public String getBody() {
        return body;
    }

    public String getTitle() {
        return title;
    }

    public LocalDateTime getCreatedDate()
    {
        LocalDateTime answer = createddate;
        return answer;
    }
    public LocalDateTime getModifiedDate()
    {
        LocalDateTime answer = modifieddate;
        return answer;
    }
    public Boolean isBlind()
    {
        return this.isblind;
    }
}
