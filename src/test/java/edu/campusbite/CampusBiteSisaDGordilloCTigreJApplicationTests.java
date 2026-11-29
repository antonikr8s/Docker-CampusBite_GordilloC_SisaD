package edu.campusbite;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;

@SpringBootTest(properties = "campusbite.cocina.habilitada=false")
@ContextConfiguration(initializers = BaseDatosPruebas.class)
class CampusBiteSisaDGordilloCTigreJApplicationTests {

    @Test
    void contextLoads() {
    }

}
