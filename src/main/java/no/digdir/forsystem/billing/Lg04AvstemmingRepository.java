package no.digdir.forsystem.billing;

import java.util.List;

import org.springframework.data.repository.ListCrudRepository;

public interface Lg04AvstemmingRepository extends ListCrudRepository<Lg04Avstemming, Long> {

    List<Lg04Avstemming> findByKjoringIdOrderById(Long kjoringId);
}
