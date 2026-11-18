package dev.seomyeongin.pantry.ingredient;

import dev.seomyeongin.pantry.ingredient.IngredientDtos.AliasRequest;
import dev.seomyeongin.pantry.ingredient.IngredientDtos.CreateRequest;
import dev.seomyeongin.pantry.ingredient.IngredientDtos.IngredientResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ingredients")
public class IngredientController {

    private final IngredientService service;

    public IngredientController(IngredientService service) {
        this.service = service;
    }

    @GetMapping
    List<IngredientResponse> search(@RequestParam(defaultValue = "") String q) {
        return service.search(q);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    IngredientResponse create(@Valid @RequestBody CreateRequest req) {
        return service.create(req);
    }

    @PostMapping("/{id}/aliases")
    IngredientResponse addAlias(@PathVariable Long id, @Valid @RequestBody AliasRequest req) {
        return service.addAlias(id, req.alias(), IngredientAlias.Source.USER);
    }
}
