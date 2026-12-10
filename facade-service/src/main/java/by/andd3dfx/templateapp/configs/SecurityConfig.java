package by.andd3dfx.templateapp.configs;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityConfigurerAdapter;

/**
 * Based on this article: https://www.baeldung.com/spring-boot-https-self-signed-certificate
 */
@EnableWebSecurity
public class SecurityConfig extends WebSecurityConfigurerAdapter {

    @Override
    protected void configure(HttpSecurity http) throws Exception {
        // This is a stateless REST API consumed by other services, not by a browser.
        // CSRF tokens cannot be provided by machine-to-machine clients, so CSRF is disabled.
        // Authentication/authorization must be enforced separately (e.g. via mTLS).
        http.csrf().disable()
            .authorizeRequests()
            .antMatchers("/**")
            .permitAll();
    }
}
