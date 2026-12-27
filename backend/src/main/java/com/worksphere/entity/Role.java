package com.worksphere.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "roles")
public class Role {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, unique = true, length = 20)
    private Enums.RoleName name;

    public Role() {}

    public Role(Enums.RoleName name) {
        this.name = name;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Enums.RoleName getName() { return name; }
    public void setName(Enums.RoleName name) { this.name = name; }
}
