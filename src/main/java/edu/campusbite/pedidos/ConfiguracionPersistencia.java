package edu.campusbite.pedidos;


import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// AQUI SE CONFIGURA LA CONEXION DE BASE DE DATOS
@Configuration
public class ConfiguracionPersistencia {
// DICE QUE LAS CONEXIONES SE CIERRAN CUANDO SE APAGA EL SERVICIO DE PEDIDOS
    // NOTIFICACIONES TIENE SU PROPIO PAQUETE Y CONFIGURACIÓN. ESTE ES SOLO DE PEDIDOS.
    @Bean(destroyMethod = "close")
    public HikariDataSource dataSource(
            @Value("${spring.datasource.url}") String url,
            @Value("${spring.datasource.username}") String usuario,
            @Value("${spring.datasource.password}") String contraseña) {

        HikariDataSource conexiones = new HikariDataSource();
        conexiones.setJdbcUrl(url);
        conexiones.setUsername(usuario);
        conexiones.setPassword(contraseña);

        return conexiones;
    }
}
