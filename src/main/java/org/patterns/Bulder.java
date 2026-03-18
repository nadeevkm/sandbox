package org.patterns;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;


// General
class Person {
    private String name;
    private int age;

    private Person(String name, int age){
        this.name = name;
        this.age = age;
    }

    public static PersonBuilder builder(){
        return new PersonBuilder();
    }

    public static  class PersonBuilder{
        private String name;
        private int age;

        public PersonBuilder name(String name){
            this.name = name;
            return this;
        }

        public PersonBuilder age(int age){
            this.age = age;
            return this;
        }

        public Person build(){
            // validations
            return new Person(name, age);
        }
    }
}



// Practical example
// Say we have an Accounts table, and we want to have
// an AccountSpecification class for flexible set of account filters within select
class AccountSpecification {

    private static final String SELECT_PREFIX = "select * from account ac";
    private static final String SELECT_POSTFIX = "order by ac.is desc limit 10";

    private final Map<String, Object> queryParams;
    private final String query;

    public String getQuery(){
        return query;
    }

    public Map<String, Object> getParams(){
        return queryParams;
    }

    private enum Filter{
        REGION ("ac.region", "region"),
        CITY ("ac.city", "city");

        private final String selector;
        private final String paramName;

        Filter(String selector, String paramName){
            this.selector = selector;
            this.paramName = paramName;
        }

        String equalityCondition(){
            return selector + " = :" + paramName;
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    private AccountSpecification(EnumMap<Filter, String> filterValues){
        var params = new HashMap<String, Object>();
        if (filterValues.isEmpty()){
            query = String.join(" ",SELECT_PREFIX, SELECT_POSTFIX);
        } else {
            var whereClauseBuilder = new StringBuilder();
            for (var pair : filterValues.entrySet()){
                whereClauseBuilder.append(whereClauseBuilder.isEmpty() ? "where " : " and ");
                whereClauseBuilder.append(pair.getKey().equalityCondition());
                params.put(pair.getKey().paramName, pair.getValue());
            }
            query = String.join(" ", SELECT_PREFIX, whereClauseBuilder, SELECT_POSTFIX);
        }
        // !!! important -> create immutable copy
        queryParams = Map.copyOf(params);
    }

    public static final class Builder {
        private final EnumMap<Filter, String> values = new EnumMap<>(Filter.class);

        public Builder withRegion(String region){
            if (region != null && !region.isBlank()) {
                values.put(Filter.REGION, region);
            }
            return this;
        }

        public Builder withCity(String city){
            if (city != null && !city.isBlank()) {
                values.put(Filter.CITY, city);
            }
            return this;
        }

        public AccountSpecification build(){
            return new AccountSpecification(values);
        }
    }
}

class Main {
    public static void main(String[] args) {
        var accSpecif1 = AccountSpecification.builder()
                .build();
        var q1 = accSpecif1.getQuery();
        var p1 = accSpecif1.getParams();

        var accSpecif2 = AccountSpecification.builder()
                .withRegion("America")
                .build();
        var q2 = accSpecif2.getQuery();
        var p2 = accSpecif2.getParams();

        var accSpecif3 = AccountSpecification.builder()
                .withRegion("America")
                .withCity("NY")
                .build();
        var q3 = accSpecif3.getQuery();
        var p3 = accSpecif3.getParams();


        var pp = 1;
    }
}


