package com.back.simpleDb;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Setter
@Getter
public class Article {

    long id;
    String title;
    String body;
    LocalDateTime createdDate;
    LocalDateTime modifiedDate;
    boolean isBlind;

    public Article() {
    }

}
