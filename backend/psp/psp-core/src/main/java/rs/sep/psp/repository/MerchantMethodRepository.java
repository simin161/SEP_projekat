package rs.sep.psp.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import rs.sep.psp.model.MerchantMethod;
import rs.sep.psp.model.MerchantMethodId;

import java.util.List;
import java.util.UUID;

public interface MerchantMethodRepository extends JpaRepository<MerchantMethod, MerchantMethodId> {

    @Query("select count(mm) from MerchantMethod mm where mm.id.merchantId = :merchantId and mm.active = true")
    long countActive(@Param("merchantId") UUID merchantId);

    @Query("select mm from MerchantMethod mm where mm.id.merchantId = :merchantId")
    List<MerchantMethod> findAllByMerchant(@Param("merchantId") UUID merchantId);
}
