package ci553.happyshop.client.customer;

public class CustomerController {
    public CustomerModel cusModel;

    public void search(String id, String keyword) {
        cusModel.search(id, keyword);
    }

    public void selectStore(ci553.happyshop.catalogue.PickupStore store) {
        cusModel.selectStore(store);
    }

    public void selectProduct(ci553.happyshop.catalogue.Product product) {
        cusModel.selectSearchResult(product);
    }

    public void changeQuantity(String productId, int delta) {
        cusModel.changeQuantity(productId, delta);
    }

    public void removeProduct(String productId) {
        cusModel.removeProduct(productId);
    }

    public void reserveTrolley() {
        cusModel.reserveTrolley();
    }

    public void checkout(String paymentMode) {
        cusModel.checkOut(paymentMode);
    }

    public void doAction(String action) {
        switch (action) {
            case "Add to Trolley":
                cusModel.addToTrolley();
                break;
            case "Cancel":
                cusModel.cancel();
                break;
            case "Check Out":
                cusModel.checkOut();
                break;
            case "Reserve":
                cusModel.reserveTrolley();
                break;
            case "OK & Close":
                cusModel.closeReceipt();
                break;
        }
    }

}
