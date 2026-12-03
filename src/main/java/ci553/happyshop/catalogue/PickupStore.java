package ci553.happyshop.catalogue;

/** A HappyShop branch that customers can select for order collection. */
public record PickupStore(String id, String name, String area) {
    @Override
    public String toString() {
        return name + " — " + area;
    }
}
