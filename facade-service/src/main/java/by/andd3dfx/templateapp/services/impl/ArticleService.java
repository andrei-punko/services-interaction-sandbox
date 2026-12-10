package by.andd3dfx.templateapp.services.impl;

import by.andd3dfx.templateapp.dto.ArticleDto;
import by.andd3dfx.templateapp.dto.ArticleUpdateDto;
import by.andd3dfx.templateapp.dto.PageResult;
import by.andd3dfx.templateapp.services.IArticleService;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

@Service
@RequiredArgsConstructor
public class ArticleService implements IArticleService {

    @Value("${articles-service.articles-url}")
    private String articlesServiceUrl;

    private final RestTemplate restTemplate;

    @Override
    public ArticleDto create(ArticleDto articleDto) {
        return restTemplate.postForObject(articlesServiceUrl, articleDto, ArticleDto.class);
    }

    @Override
    public ArticleDto read(Long id) {
        return restTemplate.getForObject(articlesServiceUrl + "/" + id, ArticleDto.class);
    }

    @Override
    public void update(Long id, ArticleUpdateDto articleUpdateDto) {
        restTemplate.patchForObject(articlesServiceUrl + "/" + id, articleUpdateDto, String.class);
    }

    @Override
    public void delete(Long id) {
        restTemplate.delete(articlesServiceUrl + "/" + id);
    }

    @Override
    public PageResult readArticles(Integer pageNo, Integer pageSize, String sortBy) {
        var urlBuilder = UriComponentsBuilder.fromHttpUrl(articlesServiceUrl)
            .queryParam("page", pageNo)
            .queryParam("size", pageSize);
        if (StringUtils.isNotBlank(sortBy)) {
            urlBuilder.queryParam("sort", sortBy);
        }
        return restTemplate.getForObject(urlBuilder.build().toUriString(), PageResult.class);
    }
}
